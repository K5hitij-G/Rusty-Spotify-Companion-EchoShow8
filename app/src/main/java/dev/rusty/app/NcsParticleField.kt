package dev.rusty.app

import kotlin.math.*

/**
 * Lightweight native adaptation of Konsl/spicetify-visualizer's NCS particle shader,
 * commit 5f2c41a55506fb54768467ca28269f8c8d999796 (MIT).
 * See assets/licenses/spicetify-visualizer.txt. Noise sampling is reduced via a
 * coarse field; particle projection and amplitude-dependent feathering follow
 * the upstream shader. No separately drawn outline or rigid rotating sphere.
 */
internal class NcsParticleField(private val size:Int, private val grid:Int=112, private val thinRim:Boolean=true) {
    private val fieldSize=17
    private val field=FloatArray(fieldSize*fieldSize)
    private val coords=FloatArray(grid){it.toFloat()/(grid-1)}
    private val low=IntArray(grid){min(fieldSize-2,(coords[it]*(fieldSize-1)).toInt())}
    private val mix=FloatArray(grid){coords[it]*(fieldSize-1)-low[it]}
    private val mask=IntArray(size*size)
    private val horizontal=IntArray(size*size)
    private val pixels=IntArray(size*size)
    private val gradients=intArrayOf(0,1,1, 0,-1,1, 0,1,-1, 0,-1,-1,
        1,0,1, -1,0,1, 1,0,-1, -1,0,-1, 1,1,0, -1,1,0, 1,-1,0, -1,-1,0)
    private fun lerp(a:Float,b:Float,t:Float)=a+(b-a)*t
    private fun fade(t:Float)=t*t*t*(t*(t*6-15)+10)
    private fun grad(seed:Int,x:Int,y:Int,z:Int,dx:Float,dy:Float,dz:Float):Float{
        var h=(seed xor (x*501125321) xor (y*1136930381) xor (z*1720413743))*0x27d4eb2d
        h=h xor (h shr 15)
        val k=((h and 63)%12)*3
        return dx*gradients[k]+dy*gradients[k+1]+dz*gradients[k+2]
    }
    private fun perlin(seed:Int,x:Float,y:Float,z:Float):Float{
        val ix=floor(x).toInt();val iy=floor(y).toInt();val iz=floor(z).toInt()
        val dx=x-ix;val dy=y-iy;val dz=z-iz
        val sx=fade(dx);val sy=fade(dy);val sz=fade(dz)
        val a=lerp(grad(seed,ix,iy,iz,dx,dy,dz),grad(seed,ix+1,iy,iz,dx-1,dy,dz),sx)
        val b=lerp(grad(seed,ix,iy+1,iz,dx,dy-1,dz),grad(seed,ix+1,iy+1,iz,dx-1,dy-1,dz),sx)
        val c=lerp(grad(seed,ix,iy,iz+1,dx,dy,dz-1),grad(seed,ix+1,iy,iz+1,dx-1,dy,dz-1),sx)
        val d=lerp(grad(seed,ix,iy+1,iz+1,dx,dy-1,dz-1),grad(seed,ix+1,iy+1,iz+1,dx-1,dy-1,dz-1),sx)
        return lerp(lerp(a,b,sy),lerp(c,d,sy),sz)*.9649214f
    }
    fun render(amplitude:Float,offset:Float,seed:Int,color:Int):IntArray{
        val amp=amplitude.coerceIn(0f,1f)
        val sphereRadius=.675f+.225f*amp
        val feather=(amp+3f)*(amp+3f)*(45f/1568f)
        val featherRadius=sphereRadius-feather
        val noiseAmp=.288f
        for(y in 0 until fieldSize)for(x in 0 until fieldSize){
            val fx=x*4f/(fieldSize-1);val fy=y*4f/(fieldSize-1)
            field[y*fieldSize+x]=(perlin(seed,fx,fy,offset)+.5f*perlin(seed+1,fx*1.5f,fy*1.5f,offset*1.5f)+.25f*perlin(seed+2,fx*2.25f,fy*2.25f,offset*2.25f))*(noiseAmp/1.75f)
        }
        mask.fill(0)
        val center=size*.5f
        for(y in 0 until grid){
            val a=low[y]*fieldSize;val b=a+fieldSize;val ty=mix[y]
            for(x in 0 until grid){
                val i=low[x];val tx=mix[x]
                val noise=lerp(lerp(field[a+i],field[a+i+1],tx),lerp(field[b+i],field[b+i+1],tx),ty)
                val px=coords[x]*.9f-.45f+noise
                val py=coords[y]*.9f-.45f+noise
                // A slightly deeper projection compensates for the smaller particle grid.
                val pz=(noise+.5f*noiseAmp)*amp*.78f
                val original=sqrt(px*px+py*py+pz*pz).coerceAtLeast(.00001f)
                val dist=min(sphereRadius,original)
                val strength=1f-((dist-featherRadius)/feather).coerceIn(0f,1f)
                val projected=dist+strength*(sphereRadius-dist)
                val factor=projected/original
                val xx=px*factor;val yy=py*factor
                val outX=center+xx*center;val outY=center+yy*center
                val planar=xx*xx+yy*yy
                val rim=planar>sphereRadius*sphereRadius*.94f
                // The compressed rim has many redundant overlapping samples.
                // Thin it deterministically; never randomly flicker particles between frames.
                if(thinRim && rim && ((x*7+y*11) and 3)==0)continue
                val ix=outX.toInt().coerceIn(1,size-2);val iy=outY.toInt().coerceIn(1,size-2)
                val index=iy*size+ix
                val bright=if(rim) (if(thinRim)190 else 150) else 220
                val fx=outX-ix;val fy=outY-iy
                mask[index]=min(255,mask[index]+(bright*(1-fx)*(1-fy)).toInt())
                mask[index+1]=min(255,mask[index+1]+(bright*fx*(1-fy)).toInt())
                mask[index+size]=min(255,mask[index+size]+(bright*(1-fx)*fy).toInt())
                mask[index+size+1]=min(255,mask[index+size+1]+(bright*fx*fy).toInt())
            }
        }
        // Two separable sliding-window passes; no thousands of Canvas draw calls.
        val blur=3
        for(y in 0 until size){
            val row=y*size;var sum=0
            for(x in 0..blur)sum+=mask[row+x]
            for(x in 0 until size){
                horizontal[row+x]=sum
                if(x-blur>=0)sum-=mask[row+x-blur]
                if(x+blur+1<size)sum+=mask[row+x+blur+1]
            }
        }
        val rgb=color and 0xffffff
        for(x in 0 until size){
            var sum=0
            for(y in 0..blur)sum+=horizontal[y*size+x]
            for(y in 0 until size){
                val i=y*size+x
                val a=max(mask[i],(sum/23).coerceAtMost(200))
                pixels[i]=(a shl 24) or rgb
                if(y-blur>=0)sum-=horizontal[(y-blur)*size+x]
                if(y+blur+1<size)sum+=horizontal[(y+blur+1)*size+x]
            }
        }
        return pixels
    }
}
