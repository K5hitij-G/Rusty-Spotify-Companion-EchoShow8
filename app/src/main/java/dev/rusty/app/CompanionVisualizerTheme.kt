package dev.rusty.app

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.media.audiofx.Visualizer
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.*

/** Upstream NCS particle projection with locally measured amplitude and bounded rendering cost. */
class CompanionVisualizerTheme: ScreensaverTheme {
    private lateinit var ring:ParticleView
    override fun createView(context:Context,parent:ViewGroup,host:ScreensaverHost):View =
        ParticleView(context).also { ring=it }
    override fun bind(state:ReceiverDashboardState,is24Hour:Boolean){ring.bind(state,is24Hour)}
    override fun onShown(){ring.start()}
    override fun onHidden(){ring.stop()}
    override fun onExitStarted(){ring.stop()}
}

private class ParticleView(context:Context):View(context) {
    private val textureSize=320
    private val texture=Bitmap.createBitmap(textureSize,textureSize,Bitmap.Config.ARGB_8888)
    private var field:NcsParticleField?=null
    private var worker:java.util.concurrent.ExecutorService?=null
    private var busy=false
    private var generation=0
    private val texturePaint=Paint(Paint.FILTER_BITMAP_FLAG)
    private val destination=RectF()
    private val paint=TextPaintCompat()
    private val bgPaint=Paint()
    private val displayFont=ResourcesCompat.getFont(context,R.font.bricolage_regular)?:Typeface.DEFAULT
    private val bodyFont=ResourcesCompat.getFont(context,R.font.hanken_medium)?:Typeface.DEFAULT
    private val hsv=FloatArray(3)
    private var bgColor=0
    private var bgW=0
    private var bgH=0
    private var capture:Visualizer?=null
    private var waveform=ByteArray(0)
    private var running=false
    private var playing=false
    private var failed=false
    private var title=""
    private var artist=""
    private var clock=""
    private var seed=1
    private var amplitude=0f
    private var offset=0f
    private var floor=.001f
    private var ceiling=.006f
    private var signal=0f
    private var lastSignal=0L
    private var started=0L
    private var lastFrame=0L
    private var logStart=0L
    private var frames=0
    private var workerNanos=0L
    private var minAmp=1f
    private var maxAmp=0f
    private val samples=FloatArray(5)
    private var sampleIndex=0
    private val refresh=object:Runnable {
        override fun run(){
            if(!running)return
            val now=SystemClock.elapsedRealtime()
            if(now-lastFrame<28L){postOnAnimation(this);return}
            val dt=(now-lastFrame).coerceIn(0L,100L)/1000f
            lastFrame=now
            val v=capture
            var measured=0f
            if(playing&&v!=null&&runCatching{v.getWaveForm(waveform)==Visualizer.SUCCESS}.getOrDefault(false)){
                var energy=0f;var peak=0f
                for(b in waveform){
                    val sample=((b.toInt() and 255)-128)/128f
                    energy+=sample*sample
                    peak=max(peak,abs(sample))
                }
                measured=(.80f*sqrt(energy/waveform.size)+.20f*peak)
                if(measured>.0008f)lastSignal=now
            }
            if(playing&&measured>.0008f){
                floor+=(measured-floor)*(if(measured<floor).10f else .002f)
                ceiling+=(measured-ceiling)*(if(measured>ceiling).25f else .008f)
                val relative=((measured-floor)/(ceiling-floor).coerceAtLeast(.0015f)).coerceIn(0f,1f)
                signal=(relative*.70f+.30f*(measured/ceiling.coerceAtLeast(.002f)).coerceIn(0f,1f)).coerceIn(0f,1f)
            }else signal=0f
            samples[sampleIndex]=signal;sampleIndex=(sampleIndex+1)%samples.size
            var avg=0f
            for(s in samples)avg+=s/samples.size
            amplitude+=(avg-amplitude)*(if(avg>amplitude).72f else .45f)
            // Upstream advances the 3D noise through time plus integrated amplitude.
            if(playing&&now-lastSignal<1500L)offset+=(.5f+amplitude)*.75f*dt
            submitFrame()
            postOnAnimation(this)
        }
    }
    fun bind(state:ReceiverDashboardState,is24Hour:Boolean){
        playing=state.status=="Playing"
        if(title!=state.trackTitle||artist!=state.trackArtist){
            title=state.trackTitle;artist=state.trackArtist
            seed=(title+"|"+artist).hashCode()
            floor=.001f;ceiling=.006f
        }
        clock=ClockFormat.time(System.currentTimeMillis(),is24Hour,resources.configuration.locales[0],java.util.TimeZone.getDefault())
        invalidate()
    }
    fun start(){
        if(running)return
        running=true;failed=false;started=SystemClock.elapsedRealtime();lastFrame=started;logStart=started
        generation++;busy=false
        field=NcsParticleField(textureSize)
        worker=java.util.concurrent.Executors.newSingleThreadExecutor()
        frames=0;workerNanos=0L;minAmp=1f;maxAmp=0f;lastSignal=0L
        if(ContextCompat.checkSelfPermission(context,android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){
            try{
                val v=Visualizer(0);capture=v
                val range=Visualizer.getCaptureSizeRange()
                v.captureSize=1024.coerceIn(range[0],range[1])
                v.scalingMode=Visualizer.SCALING_MODE_AS_PLAYED
                waveform=ByteArray(v.captureSize)
                check(v.setEnabled(true)==Visualizer.SUCCESS)
                android.util.Log.d("CompanionSpectrum","NCS particle field output mix started size="+v.captureSize)
            }catch(e:Exception){
                android.util.Log.w("CompanionSpectrum","Output mix unavailable",e);release();failed=true
            }
        }else failed=true
        post(refresh)
    }
    private fun release(){capture?.let{v->runCatching{v.enabled=false};runCatching{v.release()}};capture=null}
    fun stop(){
        running=false;generation++;busy=false
        removeCallbacks(refresh);release();samples.fill(0f);amplitude=0f
        worker?.shutdownNow();worker=null;field=null
    }
    override fun onDetachedFromWindow(){stop();super.onDetachedFromWindow()}
    private fun accentColor():Int{
        Color.colorToHSV(CompanionPalette.colors[0],hsv)
        if(hsv[1]<.18f)hsv[0]=110f
        hsv[1]=.94f;hsv[2]=1f
        return Color.HSVToColor(hsv)
    }
    private fun submitFrame(){
        val engine=field ?: return
        val executor=worker ?: return
        if(busy||!running)return
        busy=true
        val amp=amplitude;val time=offset;val trackSeed=seed;val epoch=generation;val accent=accentColor()
        executor.execute {
            val begin=System.nanoTime()
            val pixels=engine.render(amp,time,trackSeed,accent)
            val elapsed=System.nanoTime()-begin
            post {
                if(epoch==generation&&running){
                    texture.setPixels(pixels,0,textureSize,0,0,textureSize,textureSize)
                    busy=false
                    workerNanos+=elapsed
                    minAmp=min(minAmp,amp);maxAmp=max(maxAmp,amp)
                    if(++frames>=90){
                        val now=SystemClock.elapsedRealtime()
                        android.util.Log.d("CompanionSpectrum","NCS render fps="+(frames*1000f/(now-logStart).coerceAtLeast(1L))+" workerMs="+(workerNanos/frames/1000000.0)+" amplitude="+minAmp+".."+maxAmp)
                        logStart=now;frames=0;workerNanos=0L;minAmp=1f;maxAmp=0f
                    }
                    invalidate()
                }
            }
        }
    }
    override fun onDraw(canvas:Canvas){
        val w=width.toFloat();val h=height.toFloat();if(w<=0||h<=0)return
        val s=min(w,h);val landscape=w>h*1.15f
        val x=if(landscape)w*.68f else w*.5f
        val y=if(landscape)h*.5f else h*.39f
        val color=CompanionPalette.colors[0]
        val accent=accentColor()
        if(bgPaint.shader==null||bgColor!=color||bgW!=width||bgH!=height){
            bgColor=color;bgW=width;bgH=height
            bgPaint.shader=RadialGradient(x,y,max(w,h)*.83f,ColorUtils.blendARGB(0xff08090d.toInt(),color,.22f),0xff08090d.toInt(),Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f,0f,w,h,bgPaint)
        val half=s*(if(landscape).46f else .36f)
        destination.set(x-half,y-half,x+half,y+half)
        canvas.drawBitmap(texture,null,destination,texturePaint)
        val tx=if(landscape)w*.245f else w*.5f
        val textWidth=if(landscape)w*.40f else w*.9f
        fun label(text:String,cy:Float,size:Float,font:Typeface,c:Int){
            paint.typeface=font;paint.textSize=size;paint.color=c;paint.textAlign=Paint.Align.CENTER
            val ell=android.text.TextUtils.ellipsize(text,paint,textWidth,android.text.TextUtils.TruncateAt.END).toString()
            canvas.drawText(ell,tx,cy-(paint.ascent()+paint.descent())/2,paint)
        }
        label(clock,if(landscape)h*.34f else h*.76f,s*.09f,displayFont,Color.WHITE)
        label(if(playing)"LIVE VISUALIZER" else "PAUSED",if(landscape)h*.44f else h*.83f,s*.02f,bodyFont,accent)
        label(title,if(landscape)h*.54f else h*.875f,s*.041f,bodyFont,Color.WHITE)
        label(artist,if(landscape)h*.60f else h*.925f,s*.026f,bodyFont,0xffd5d0d5.toInt())
        val message=when{
            failed->"Audio spectrum unavailable or permission denied"
            playing&&SystemClock.elapsedRealtime()-started>3500&&SystemClock.elapsedRealtime()-lastSignal>3500->"No audio signal exposed by device"
            else->"Tap anywhere to return"
        }
        if(landscape)label(message,h*.72f,s*.018f,bodyFont,0xffd0ccd2.toInt())
    }
    private class TextPaintCompat:android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
}
