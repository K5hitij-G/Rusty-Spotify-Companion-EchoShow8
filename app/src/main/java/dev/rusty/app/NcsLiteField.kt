package dev.rusty.app

import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.ColorUtils
import kotlin.math.*

/**
 * CPU/low-resolution adaptation of Konsl's MIT-licensed NCSVisualizer and
 * shaders/ncs-visualizer/particle.ts (upstream 5f2c41a55506fb54768467ca28269f8c8d999796).
 * See assets/licenses/spicetify-visualizer.txt.
 * The actual shape is produced by projected particles, not a stroked circle.
 */
internal class NcsLiteField(private val size:Int) {
    private val n=96
    private val grid=21
    private val field=FloatArray(grid*grid)
    private val points=FloatArray(n*n*2)
    private val glow=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND;strokeWidth=4.0f }
    private val dot=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND;strokeWidth=1.65f }
    private val lower=IntArray(n){i->(((i+.5f)/n)*(grid-1)).toInt().coerceAtMost(grid-2)}
    private val fraction=FloatArray(n){i->((i+.5f)/n)*(grid-1)-lower[i]}
    private val coord=FloatArray(n){i->((i+.5f)/n)*.9f-.45f}
    private val gradients=intArrayOf(0,1,1, 0,-1,1, 0,1,-1, 0,-1,-1,
        1,0,1, -1,0,1, 1,0,-1, -1,0,-1, 1,1,0, -1,1,0, 1,-1,0, -1,-1,0)
    private fun mix(a:Float,b:Float,t:Float)=a+(b-a)*t
    private fun fade(t:Float)=t*t*t*(t*(t*6f-15f)+10f)
    private fun grad(seed:Int,x:Int,y:Int,z:Int,dx:Float,dy:Float,dz:Float):Float{
        var hash=(seed xor (x*501125321) xor (y*1136930381) xor (z*1720413743))*0x27d4eb2d
        hash=hash xor (hash shr 15)
        val index=(hash and 252) shr 2
        // FastNoiseLite gradient table used by upstream: five repeated groups and four tail entries.
        val k=if(index<60)index%12 else when(index){60->8;61->1;62->9;else->3}
        val i=k*3
        return dx*gradients[i]+dy*gradients[i+1]+dz*gradients[i+2]
    }
    private fun perlin(seed:Int,x:Float,y:Float,z:Float):Float{
        val ix=floor(x).toInt();val iy=floor(y).toInt();val iz=floor(z).toInt()
        val dx=x-ix;val dy=y-iy;val dz=z-iz
        val sx=fade(dx);val sy=fade(dy);val sz=fade(dz)
        val a=mix(grad(seed,ix,iy,iz,dx,dy,dz),grad(seed,ix+1,iy,iz,dx-1,dy,dz),sx)
        val b=mix(grad(seed,ix,iy+1,iz,dx,dy-1,dz),grad(seed,ix+1,iy+1,iz,dx-1,dy-1,dz),sx)
        val c=mix(grad(seed,ix,iy,iz+1,dx,dy,dz-1),grad(seed,ix+1,iy,iz+1,dx-1,dy,dz-1),sx)
        val d=mix(grad(seed,ix,iy+1,iz+1,dx,dy-1,dz-1),grad(seed,ix+1,iy+1,iz+1,dx-1,dy-1,dz-1),sx)
        return mix(mix(a,b,sy),mix(c,d,sy),sz)*.9649214f
    }
    fun render(canvas:Canvas,amp:Float,offset:Float,seed:Int,color:Int){
        val a=amp.coerceIn(0f,1f)
        // Original renderer samples 322x322 noise positions. Interpolate a coarse
        // grid instead; this preserves coherent motion at a fraction of the cost.
        for(y in 0 until grid)for(x in 0 until grid){
            val u=x*4f/(grid-1);val v=y*4f/(grid-1)
            field[y*grid+x]=(perlin(seed,u,v,offset)+
                .5f*perlin(seed+1,u*1.5f,v*1.5f,offset*1.5f)+
                .25f*perlin(seed+2,u*2.25f,v*2.25f,offset*2.25f))*(.288f/1.75f)
        }
        // The upstream sphere radius and feather projection equations.
        val radius=.675f+.225f*a
        val feather=(a+3f)*(a+3f)*(45f/1568f)
        val featherRadius=radius-feather
        val half=size*.5f
        var i=0
        for(y in 0 until n){
            val gy=lower[y]*grid;val fy=fraction[y]
            for(x in 0 until n){
                val gx=lower[x];val fx=fraction[x]
                val noise=mix(mix(field[gy+gx],field[gy+gx+1],fx),
                    mix(field[gy+grid+gx],field[gy+grid+gx+1],fx),fy)
                val px=coord[x]+noise;val py=coord[y]+noise
                val pz=(noise+.144f)*a*.4f
                val length=sqrt(px*px+py*py+pz*pz).coerceAtLeast(.000001f)
                val distance=min(radius,length)
                val strength=1f-((distance-featherRadius)/feather).coerceIn(0f,1f)
                val projection=(distance+strength*(radius-distance))/length
                points[i++]=half+px*projection*half
                points[i++]=half-py*projection*half
            }
        }
        // Approximate the upstream separable glow with a cheap soft halo pass.
        glow.color=ColorUtils.setAlphaComponent(color,19)
        dot.color=color
        canvas.drawPoints(points,glow)
        canvas.drawPoints(points,dot)
    }
}
