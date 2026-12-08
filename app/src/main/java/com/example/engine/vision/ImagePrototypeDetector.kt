package com.example.engine.vision

import android.content.Context
import android.graphics.Bitmap
import com.example.data.model.*
import java.io.*
import kotlin.math.*

/** Local image patch classifier. User-labelled positive and negative examples
 * are stored on device. Normalized spatial luminance and edge features, not hue.
 * This is a prototype classifier, not a pretrained CNN. */
class ImagePrototypeDetector(context: Context) {
    private val file=File(context.filesDir,"image_prototypes_v1.bin")
    private val side=12
    private val dim=side*side*2
    private data class Example(val role:Int,val size:Float,val features:FloatArray)
    private val examples=ArrayList<Example>()
    private val roles=listOf(ObjectRole.PLAYER,ObjectRole.ENEMY,ObjectRole.PROJECTILE)
    init { runCatching { DataInputStream(file.inputStream().buffered()).use { d ->
        require(d.readInt()==1)
        repeat(d.readInt().coerceIn(0,120)){val role=d.readInt();val size=d.readFloat();val f=FloatArray(dim){d.readFloat()};if(role in -1..2 && size in .008f.. .3f)examples.add(Example(role,size,f))}
    } } }
    @Synchronized fun status()= "이미지 등록 P:${examples.count{it.role==0}} E:${examples.count{it.role==1}} B:${examples.count{it.role==2}} N:${examples.count{it.role==-1}}"
    private fun gray(c:Int)=((c ushr 16 and 255)*.299f+(c ushr 8 and 255)*.587f+(c and 255)*.114f)/255f
    private fun feature(p:FloatArray,w:Int,h:Int,x:Int,y:Int,size:Int):FloatArray?{
        val half=size/2
        if(x-half<0 || x+half>=w || y-half<0 || y+half>=h)return null
        val a=FloatArray(side*side)
        for(j in 0 until side)for(i in 0 until side){
            val xx=x-half+(i+.5f)*size/side
            val yy=y-half+(j+.5f)*size/side
            a[j*side+i]=p[yy.toInt()*w+xx.toInt()]
        }
        val avg=a.average().toFloat()
        val sd=sqrt(a.sumOf{((it-avg)*(it-avg)).toDouble()}.toFloat()/a.size)
        if(sd<.035f)return null
        return FloatArray(dim){k->
            val i=k%(side*side)
            if(k<a.size)(a[i]-avg)/(sd+.04f)
            else {
                val dx=a[min(i+1,(i/side)*side+side-1)]-a[i]
                val dy=a[min(i+side,a.lastIndex)]-a[i]
                sqrt(dx*dx+dy*dy)/(sd+.04f)
            }
        }
    }
    @Synchronized fun register(bitmap:Bitmap,role:Int,x:Float,y:Float,size:Float):Boolean{
        if(role !in -1..2 || size !in .008f.. .3f)return false
        val w=bitmap.width;val h=bitmap.height
        val p=IntArray(w*h);bitmap.getPixels(p,0,w,0,0,w,h)
        val f=feature(FloatArray(p.size){gray(p[it])},w,h,(x*w).toInt(),(y*h).toInt(),(size*w).toInt().coerceAtLeast(4))?:return false
        if(examples.count{it.role==role}>=30)examples.removeAt(examples.indexOfFirst{it.role==role})
        examples.add(Example(role,size,f))
        val tmp=File(file.parentFile,"image_prototypes.tmp")
        DataOutputStream(tmp.outputStream().buffered()).use{d->d.writeInt(1);d.writeInt(examples.size);examples.forEach{e->d.writeInt(e.role);d.writeFloat(e.size);e.features.forEach{d.writeFloat(it)}}}
        check(tmp.renameTo(file))
        return true
    }
    private fun distance(a:FloatArray,b:FloatArray):Float{
        var d=0f;for(i in a.indices){val v=a[i]-b[i];d+=v*v};return d/a.size
    }
    @Synchronized fun detect(bitmap:Bitmap,previous:Vec2?):RawVisionDetections{
        val start=System.nanoTime()
        if(examples.none{it.role==0} || examples.none{it.role==-1})return RawVisionDetections(null,emptyList(),emptyList(),emptyList(),false,false,0)
        val w=min(320,bitmap.width);val h=bitmap.height*w/bitmap.width
        val scaled=Bitmap.createScaledBitmap(bitmap,w,h,true)
        val rgb=IntArray(w*h);scaled.getPixels(rgb,0,w,0,0,w,h);if(scaled!==bitmap)scaled.recycle()
        val p=FloatArray(rgb.size){gray(rgb[it])}
        val groups=examples.filter{it.role>=0}.groupBy{(it.size*w/4).roundToInt().coerceAtLeast(2)*4}
        val negatives=examples.filter{it.role==-1}
        val found=ArrayList<DetectedObject>()
        var id=0
        for((size,group) in groups){
            val stride=max(3,size/4)
            for(y in max(size/2,h/10) until min(h-size/2,h*96/100) step stride)
            for(x in size/2 until w-size/2 step stride){
                val f=feature(p,w,h,x,y,size)?:continue
                var best:Example?=null;var d=.25f
                for(e in group){val z=distance(f,e.features);if(z<d){d=z;best=e}}
                val e=best?:continue
                val neg=negatives.minOf{distance(f,it.features)}
                if(d>=neg*.70f)continue
                found.add(DetectedObject(id++,roles[e.role].labelKo,roles[e.role],Vec2(x.toFloat()/w,y.toFloat()/h),size*.5f/w,(1f-d).coerceIn(0f,1f)))
            }
        }
        val kept=ArrayList<DetectedObject>()
        for(d in found.sortedByDescending{it.confidence}){
            if(kept.none{it.role==d.role && (it.center-d.center).length()<max(it.radius,d.radius)*.8f})kept.add(d)
            if(kept.size>=160)break
        }
        val player=kept.filter{it.role==ObjectRole.PLAYER}.maxByOrNull{it.confidence-(previous?.let{q->(it.center-q).length()}?:0f)*.5f}
        return RawVisionDetections(player,kept.filter{it.role==ObjectRole.ENEMY},kept.filter{it.role==ObjectRole.PROJECTILE},emptyList(),false,false,(System.nanoTime()-start)/1000000L)
    }
}
