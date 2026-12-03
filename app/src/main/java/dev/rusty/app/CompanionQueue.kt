package dev.rusty.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.lifecycle.lifecycleScope

/** Read-only Spotify queue, styled to match the fullscreen lyrics experience. */
object CompanionQueue {
    // Shared across dialog lifetimes, including requests finishing after dismissal.
    private val thumbnailSlots=Semaphore(3)
    fun show(activity: HomeActivity) {
        val ui = CompanionCard(activity)
        val prefs=activity.getSharedPreferences("spotify_receiver_prefs",Context.MODE_PRIVATE)
        val store=RustyApp.from(activity)
        val radius=ui.dp(24).toFloat()
        val bold=ResourcesCompat.getFont(activity,R.font.bricolage_bold)
        fun rounded(fill:Int,corner:Float,stroke:Int=0):GradientDrawable =
            GradientDrawable().apply {
                setColor(fill);cornerRadius=corner
                if(stroke!=0)setStroke(ui.dp(1).coerceAtLeast(1),stroke)
            }
        val card=FrameLayout(activity).apply {
            background=rounded(0xff18171d.toInt(),radius)
            clipToOutline=true
        }
        val wash=ImageView(activity).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        card.addView(wash,FrameLayout.LayoutParams(-1,-1))
        val shade=View(activity).apply {
            background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xa0090b10.toInt(),0xa6090b10.toInt(),0xcc090b10.toInt()))
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        card.addView(shade,FrameLayout.LayoutParams(-1,-1))
        val root=ui.column().apply {setPadding(ui.dp(24),ui.dp(20),ui.dp(24),ui.dp(20))}
        card.addView(root,FrameLayout.LayoutParams(-1,-1))
        fun label(s:String,size:Float,opacity:Float=1f,heading:Boolean=false)=ui.text(s,size).apply{
            setTextColor(Color.WHITE)
            alpha=opacity
            if(heading)typeface=bold
        }
        fun action(s:String,run:()->Unit)=ui.button(s,run).apply{
            setTextColor(Color.WHITE)
            backgroundTintList=ColorStateList.valueOf(0x20ffffff)
            strokeColor=ColorStateList.valueOf(0x25ffffff)
            cornerRadius=ui.dp(22)
        }
        fun section(body:LinearLayout,s:String){
            body.addView(label(s.uppercase(),11f,.63f).apply{letterSpacing=.14f},
                LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(13);bottomMargin=ui.dp(5)})
        }
        val head=LinearLayout(activity).apply{gravity=Gravity.CENTER_VERTICAL;orientation=LinearLayout.HORIZONTAL}
        val title=label("Play queue",25f,1f,true)
        head.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        root.addView(head)
        val description=label("Reading official Spotify queue…",13f,.65f)
        root.addView(description)
        val scroll=ScrollView(activity).apply{
            isVerticalScrollBarEnabled=false
            isVerticalFadingEdgeEnabled=true
            setFadingEdgeLength(ui.dp(24))
            clipToPadding=false
        }
        val body=ui.column()
        scroll.addView(body)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f).apply{topMargin=ui.dp(9)})
        val dialog=ui.dialog(card,.78f)
        head.addView(action("Edit in Spotify"){dialog.dismiss();CompanionSpotifyLinks.home(activity)},
            LinearLayout.LayoutParams(-2,-2).apply{marginEnd=ui.dp(8)})
        head.addView(action("Done"){dialog.dismiss()},LinearLayout.LayoutParams(-2,-2))
        var previous:OfficialSpotifySession.Companion.QueueSnapshot?=null
        var first=true
        var artUrl:String?=null
        var blurLevel=-1
        var generation=0
        var artRequest:Disposable?=null
        var artJob:Job?=null
        // Reuse Coil's process-wide cache instead of creating a separate loader on each opening.
        val loader=activity.imageLoader
        var currentCover:Bitmap?=null
        var currentThumb:ImageView?=null
        var previousPalette:List<Int>?=null
        // Load visible covers only. The shared Coil loader keeps its memory/disk caches
        // across queue openings; limit concurrent work on the Echo Show's small CPU.
        val thumbnailLoader=loader
        data class Thumbnail(val row:View,val view:ImageView,
            val song:OfficialSpotifySession.Companion.QueueSong,
            var job:Job?=null,var finished:Boolean=false,
            var attempts:Int=0,var retryAt:Long=0L)
        val thumbnails=mutableListOf<Thumbnail>()
        // Decode at twice the actual rendered size, bounded even on high-DPI devices.
        val thumbnailSize=(ui.dp(44)*2).coerceIn(96,192)
        fun clearThumbnails(){
            thumbnails.forEach{it.job?.cancel()}
            thumbnails.clear()
        }
        fun showCover(view:ImageView,drawable:android.graphics.drawable.Drawable){
            view.setPadding(0,0,0,0)
            view.scaleType=ImageView.ScaleType.CENTER_CROP
            view.setImageDrawable(drawable)
        }
        fun loadVisibleThumbnails(){
            if(!dialog.isShowing||scroll.height<=0)return
            val top=scroll.scrollY-ui.dp(65)
            val bottom=scroll.scrollY+scroll.height+ui.dp(65)
            thumbnails.forEach { item ->
                if(item.row.bottom<=top||item.row.top>=bottom){
                    item.job?.cancel();item.job=null
                }else if(!item.finished&&item.job?.isActive!=true &&
                    item.attempts<3 && android.os.SystemClock.elapsedRealtime()>=item.retryAt){
                    item.job=activity.lifecycleScope.launch{
                        thumbnailSlots.withPermit {
                            suspend fun load(urls:List<String>):Boolean{
                                for(url in urls){
                                    val result=thumbnailLoader.execute(
                                        ImageRequest.Builder(activity).data(url)
                                            .size(thumbnailSize,thumbnailSize).allowHardware(false).build())
                                    if(result is SuccessResult){
                                        if(dialog.isShowing)showCover(item.view,result.drawable)
                                        return true
                                    }
                                }
                                return false
                            }
                            val direct=load(item.song.artworkUrls)
                            val loaded=direct || (item.song.trackReference?.let { track ->
                                    val urls=withContext(Dispatchers.IO){
                                        QueueArtwork.lookup(track)
                                    }
                                    load(urls.filterNot { it in item.song.artworkUrls })
                                } ?: false)
                            item.finished=loaded
                            if(!loaded){
                                item.attempts++
                                item.retryAt=android.os.SystemClock.elapsedRealtime()+35_000L
                            }
                        }
                    }
                }
            }
        }
        fun updateArtwork(){
            val url=store.snapshot.state.coverArtUrl
            val level=ArtworkProcessor.blurLevel(prefs)
            if(previousPalette!=CompanionPalette.colors){
                previousPalette=CompanionPalette.colors
                card.background=CompanionPalette.glass(radius)
            }
            if(url==artUrl&&level==blurLevel)return
            artUrl=url;blurLevel=level
            val token=++generation
            artRequest?.dispose();artJob?.cancel()
            currentCover=null;currentThumb?.apply{
                setPadding(ui.dp(10),ui.dp(10),ui.dp(10),ui.dp(10))
                scaleType=ImageView.ScaleType.CENTER_INSIDE
                setImageResource(R.drawable.ic_music_note)
            };wash.setImageDrawable(null)
            if(url.isNullOrBlank())return
            val request=ImageRequest.Builder(activity).data(url).size(Size.ORIGINAL).allowHardware(false)
                .target(onSuccess={ drawable ->
                    val bitmap=(drawable as? BitmapDrawable)?.bitmap
                    if(bitmap!=null&&token==generation&&dialog.isShowing){
                        currentCover=bitmap;currentThumb?.let{showCover(it,drawable)}
                        artJob=activity.lifecycleScope.launch{
                            val blurred=withContext(Dispatchers.Default){ArtworkProcessor.blurredWash(bitmap,level)}
                            if(token==generation&&dialog.isShowing)wash.setImageBitmap(blurred)
                        }
                    }
                }).build()
            artRequest=loader.enqueue(request)
        }
        fun render(queue:OfficialSpotifySession.Companion.QueueSnapshot?){
            if(!first&&previous==queue){loadVisibleThumbnails();return}
            first=false;previous=queue
            val scrollY=scroll.scrollY
            currentThumb=null
            clearThumbnails()
            body.removeAllViews()
            if(queue==null||queue.songs.isEmpty()){
                description.text="Spotify has not published a queue for this session."
                body.addView(label("Start music on this device and open the queue again.",17f,.75f,true))
                return
            }
            val index=queue.songs.indexOfFirst{it.id==queue.activeId}
            android.util.Log.d("CompanionQueueArt","Queue items=${queue.songs.size}, direct=${queue.songs.count{it.artworkUrls.isNotEmpty()}}, bitmaps=${queue.songs.count{it.artworkBitmap!=null}}, track references=${queue.songs.count{it.trackReference!=null}}")
            val supportsJump=OfficialSpotifySession.supportsQueueJump()
            fun songRow(song:OfficialSpotifySession.Companion.QueueSong,active:Boolean){
                val row=LinearLayout(activity).apply{
                    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
                    minimumHeight=ui.dp(if(active)66 else 57)
                    setPadding(ui.dp(9),ui.dp(6),ui.dp(9),ui.dp(6))
                    if(active)background=rounded(0x20ffffff,ui.dp(14).toFloat())
                }
                val thumb=ImageView(activity).apply{
                    scaleType=ImageView.ScaleType.CENTER_INSIDE
                    background=rounded(0x22ffffff,ui.dp(8).toFloat())
                    clipToOutline=true
                    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    setPadding(ui.dp(10),ui.dp(10),ui.dp(10),ui.dp(10))
                    setImageResource(R.drawable.ic_music_note)
                    song.artworkBitmap?.let{
                        setPadding(0,0,0,0)
                        scaleType=ImageView.ScaleType.CENTER_CROP
                        setImageBitmap(it)
                    }
                }
                row.addView(thumb,LinearLayout.LayoutParams(ui.dp(44),ui.dp(44)).apply{marginEnd=ui.dp(14)})
                if(active){
                    currentThumb=thumb
                    currentCover?.let{showCover(thumb,BitmapDrawable(activity.resources,it))}
                }else if(song.artworkUrls.isNotEmpty()||song.trackReference!=null){
                    thumbnails.add(Thumbnail(row,thumb,song))
                }
                val words=ui.column()
                words.addView(label(song.title.ifBlank{"Unknown track"},if(active)21f else 18f,
                    if(active)1f else .86f,true).apply{
                    maxLines=1;ellipsize=TextUtils.TruncateAt.END
                    if(active)setShadowLayer(ui.dp(4).toFloat(),0f,0f,0x44ffffff)
                })
                if(song.artist.isNotBlank())words.addView(label(song.artist,13f,if(active).85f else .55f).apply{
                    maxLines=1;ellipsize=TextUtils.TruncateAt.END
                })
                row.addView(words,LinearLayout.LayoutParams(0,-2,1f))
                if(!active&&supportsJump){
                    row.addView(action("Play"){OfficialSpotifySession.jumpToQueueItem(song.id)})
                }
                body.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(3)})
            }
            if(index>=0){
                val upcoming=queue.songs.drop(index+1)
                description.text="${upcoming.size} upcoming · Live Spotify queue"
                section(body,"Now playing")
                songRow(queue.songs[index],true)
                section(body,"Up next")
                if(upcoming.isEmpty())body.addView(label("No further tracks are exposed in this queue.",15f,.7f))
                upcoming.forEach{song->songRow(song,false)}
            }else{
                description.text="Spotify published ${queue.songs.size} items; current position is unavailable."
                section(body,"Published queue")
                queue.songs.forEach{song->songRow(song,false)}
            }
            scroll.post{scroll.scrollTo(0,scrollY);loadVisibleThumbnails()}
        }
        var refreshJob:Job?=null
        dialog.setOnDismissListener{
            refreshJob?.cancel()
            clearThumbnails()
            scroll.setOnScrollChangeListener(null as View.OnScrollChangeListener?)
            generation++;artRequest?.dispose();artJob?.cancel()
            currentCover=null;currentThumb=null;wash.setImageDrawable(null)
            activity.keepAlive();activity.reassertImmersiveIfEnabled()
        }
        scroll.setOnScrollChangeListener { _,_,_,_,_->loadVisibleThumbnails() }
        dialog.show()
        dialog.window?.setDimAmount(.20f)
        dialog.applyCardSize(activity,.78f)
        refreshJob=activity.lifecycleScope.launch {
            while(dialog.isShowing){
                updateArtwork()
                val queue=withContext(Dispatchers.IO){OfficialSpotifySession.queueSnapshot()}
                if(!dialog.isShowing)break
                render(queue)
                delay(2000L)
            }
        }
    }
}
