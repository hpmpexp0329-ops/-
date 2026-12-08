package com.example.engine.learning

import android.content.Context
import android.graphics.Bitmap
import com.example.data.model.Vec2
import java.io.File
import java.io.DataOutputStream
import java.io.BufferedOutputStream

/** Records actual observations, not invented rewards. Bounded local storage. */
class CombatReplay(context: Context) {
    private val dir=File(context.filesDir,"combat_replay_v3").apply{mkdirs()}
    private var session=0L
    private var index=0
    private var last=0L
    @Synchronized fun begin(){
        session=System.currentTimeMillis()
        index=0
        last=0
    }
    @Synchronized fun record(bitmap:Bitmap,now:Long,position:Vec2?,action:Vec2?,enemyCount:Int,bulletCount:Int){
        if(session==0L || now-last<250L)return
        last=now
        val name="${session}_${index++}"
        val tmp=File(dir,"$name.tmp")
        val target=File(dir,"$name.bin")
        val w=minOf(360,bitmap.width)
        val h=(bitmap.height*w/bitmap.width).coerceAtLeast(1)
        val scaled=Bitmap.createScaledBitmap(bitmap,w,h,true)
        try{
            DataOutputStream(BufferedOutputStream(tmp.outputStream())).use{out->
                out.writeInt(3);out.writeLong(now);out.writeInt(w);out.writeInt(h)
                out.writeBoolean(position!=null)
                if(position!=null){out.writeFloat(position.x);out.writeFloat(position.y)}
                out.writeBoolean(action!=null)
                if(action!=null){out.writeFloat(action.x);out.writeFloat(action.y)}
                out.writeInt(enemyCount);out.writeInt(bulletCount)
                check(scaled.compress(Bitmap.CompressFormat.JPEG,85,out))
            }
            check(tmp.renameTo(target))
            if(index%32==0){
                val files=dir.listFiles{f->f.extension=="bin"}?.sortedBy{it.lastModified()}?:emptyList()
                var total=files.sumOf{it.length()}
                for(f in files){if(total<=192L*1024*1024)break;val n=f.length();if(f.delete())total-=n}
            }
        }finally{if(scaled!==bitmap)scaled.recycle();tmp.delete()}
    }
}
