package com.example.engine.learning

import android.content.Context
import android.graphics.Bitmap
import com.example.data.model.Vec2
import java.io.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Experimental image-to-action policy. Spatial RGB and temporal differences
 * are inputs, not hand-picked HSV object labels. Only human demonstrations
 * train this model; AI actions are not treated as successful demonstrations.
 */
class VisualReplayPolicy(context: Context) {
    private val side = 24
    private val inputs = side * side * 4
    private val hidden = 48
    private val outputs = 17
    private val capacity = 6000
    private val rng = Random(712)
    private val file = File(context.filesDir, "visual_replay_v2.bin")
    private val modelFile = File(context.filesDir, "visual_policy_v2.bin")
    private data class Sample(val pixels: ByteArray, val action: Int, val episode: Int)
    private val replay = ArrayList<Sample>()
    private var previous: ByteArray? = null
    private var episode = 0
    private var seen = 0
    private var trained = 0
    private var validation = 0f
    private var ready = false
    private var w1 = FloatArray(inputs * hidden) { (rng.nextFloat() - .5f) * .04f }
    private var b1 = FloatArray(hidden)
    private var w2 = FloatArray(hidden * outputs) { (rng.nextFloat() - .5f) * .15f }
    private var b2 = FloatArray(outputs)
    init {
        runCatching {
            DataInputStream(BufferedInputStream(file.inputStream())).use { d ->
                require(d.readInt() == 20261209)
                episode = d.readInt()
                seen = d.readInt()
                repeat(d.readInt().coerceIn(0, capacity)) {
                    val ep = d.readInt(); val a = d.readInt()
                    val x = ByteArray(inputs); d.readFully(x)
                    if(a in 0 until outputs) replay.add(Sample(x,a,ep))
                }
            }
        }
        runCatching {
            DataInputStream(BufferedInputStream(modelFile.inputStream())).use { d ->
                require(d.readInt() == 20261209)
                val t=d.readInt(); val v=d.readFloat()
                val arrays=listOf(w1,b1,w2,b2).map { a -> FloatArray(a.size){d.readFloat()} }
                w1=arrays[0];b1=arrays[1];w2=arrays[2];b2=arrays[3]
                trained=t;validation=v;ready=true
            }
        }
    }
    @Synchronized fun beginEpisode() { episode++; previous=null }
    @Synchronized fun resetTemporal() { previous=null }
    @Synchronized fun encode(bitmap: Bitmap): ByteArray {
        val small=Bitmap.createScaledBitmap(bitmap,side,side,true)
        val pixels=IntArray(side*side)
        small.getPixels(pixels,0,side,0,0,side,side)
        if(small!==bitmap) small.recycle()
        val x=ByteArray(inputs)
        val old=previous
        for(i in pixels.indices) {
            val c=pixels[i];val k=i*4
            val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
            x[k]=r.toByte();x[k+1]=g.toByte();x[k+2]=b.toByte()
            val oldL=if(old==null) (r+g+b)/3 else ((old[k].toInt() and 255)+(old[k+1].toInt() and 255)+(old[k+2].toInt() and 255))/3
            x[k+3]=(((r+g+b)/3-oldL)/2+128).coerceIn(0,255).toByte()
        }
        previous=x
        return x
    }
    fun actionIndex(v: Vec2): Int = if(v.length()<.008f) 0 else
        1+((round(atan2(v.y,v.x)/(PI/8)).toInt()+16)%16)
    @Synchronized fun add(x: ByteArray, action: Int) {
        if(x.size!=inputs || action !in 0 until outputs) return
        seen++
        val s=Sample(x.copyOf(),action,episode)
        if(replay.size<capacity) replay.add(s)
        else { val i=rng.nextInt(seen); if(i<capacity) replay[i]=s }
    }
    private fun features(x: ByteArray)=FloatArray(inputs){((x[it].toInt() and 255)-128)/128f}
    private fun forward(x: FloatArray): Pair<FloatArray,FloatArray> {
        val h=FloatArray(hidden){j ->
            var z=b1[j];val k=j*inputs
            for(i in x.indices) z+=w1[k+i]*x[i]
            max(0f,z)
        }
        val y=FloatArray(outputs){j ->
            var z=b2[j];for(i in h.indices) z+=w2[j*hidden+i]*h[i];z
        }
        val m=y.maxOrNull()?:0f
        var sum=0f
        for(i in y.indices){y[i]=exp((y[i]-m).coerceIn(-40f,0f));sum+=y[i]}
        for(i in y.indices)y[i]/=sum
        return h to y
    }
    @Synchronized fun probabilities(x: ByteArray): FloatArray? =
        if(ready && x.size==inputs) forward(features(x)).second else null
    private fun step(s: Sample, lr: Float) {
        val x=features(s.pixels);val (h,p)=forward(x)
        p[s.action]-=1f
        val dh=FloatArray(hidden)
        for(j in 0 until outputs){
            val k=j*hidden
            for(i in h.indices){dh[i]+=w2[k+i]*p[j];w2[k+i]-=lr*p[j]*h[i]}
            b2[j]-=lr*p[j]
        }
        for(j in h.indices) if(h[j]>0f){
            val grad=dh[j].coerceIn(-1f,1f);val k=j*inputs
            for(i in x.indices)w1[k+i]-=lr*grad*x[i]
            b1[j]-=lr*grad
        }
    }
    private fun accuracy(samples: List<Sample>): Float {
        if(samples.isEmpty())return 0f
        return samples.count { s -> val p=forward(features(s.pixels)).second;p.indices.maxByOrNull{p[it]}==s.action }.toFloat()/samples.size
    }
    @Synchronized fun train(): String {
        // Entire episodes are held out, preventing adjacent frame leakage.
        val test=replay.filter{it.episode%4==0}.takeLast(400)
        val train=replay.filter{it.episode%4!=0}
        if(train.size<120 || test.size<30) return "학습 대기: 표본 ${replay.size}, 검증 ${test.size} (4번째 관찰 세션 필요)"
        val old=listOf(w1.copyOf(),b1.copyOf(),w2.copyOf(),b2.copyOf())
        val baseline=accuracy(test)
        val groups=train.groupBy{it.action}.values.toList()
        repeat(1000){val g=groups[rng.nextInt(groups.size)];step(g[rng.nextInt(g.size)],.001f)}
        val score=accuracy(test)
        val majority=test.groupingBy{it.action}.eachCount().values.maxOrNull()!!.toFloat()/test.size
        if(score>=baseline && score>majority+.02f){
            trained+=1000;validation=score;ready=true;saveModel()
            return "시각 정책 채택: 검증 ${(score*100).toInt()}%, 누적 학습 ${trained}회"
        }
        w1=old[0];b1=old[1];w2=old[2];b2=old[3]
        return "후보 모델 거절: 검증 ${(score*100).toInt()}%, 기존 유지"
    }
    @Synchronized fun saveReplay(){
        val tmp=File(file.parentFile,"visual_replay.tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream())).use{d->
            d.writeInt(20261209);d.writeInt(episode);d.writeInt(seen);d.writeInt(replay.size)
            replay.forEach{d.writeInt(it.episode);d.writeInt(it.action);d.write(it.pixels)}
        }
        check(tmp.renameTo(file))
    }
    private fun saveModel(){
        val tmp=File(modelFile.parentFile,"visual_policy.tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream())).use{d->
            d.writeInt(20261209);d.writeInt(trained);d.writeFloat(validation)
            listOf(w1,b1,w2,b2).forEach{a->a.forEach{d.writeFloat(it)}}
        }
        check(tmp.renameTo(modelFile))
    }
    @Synchronized fun status()="시각 경험 ${replay.size}/${seen} · 세션 ${episode} · 학습 ${trained}회 · 검증 ${(validation*100).toInt()}%"
}
