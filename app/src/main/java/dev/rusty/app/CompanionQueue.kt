package dev.rusty.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.res.ResourcesCompat
import coil.ImageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope

/** Read-only Spotify queue, styled to match the fullscreen lyrics experience. */
object CompanionQueue {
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
        val handler=Handler(Looper.getMainLooper())
        var previous:OfficialSpotifySession.Companion.QueueSnapshot?=null
        var first=true
        var artUrl:String?=null
        var blurLevel=-1
        var generation=0
        var artRequest:Disposable?=null
        var artJob:Job?=null
        val loader=ImageLoader(activity)
        var currentCover:Bitmap?=null
        var currentThumb:ImageView?=null
        var previousPalette:List<Int>?=null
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
            currentCover=null;currentThumb?.setImageDrawable(null);wash.setImageDrawable(null)
            if(url.isNullOrBlank())return
            val request=ImageRequest.Builder(activity).data(url).size(Size.ORIGINAL).allowHardware(false)
                .target(onSuccess={ drawable ->
                    val bitmap=(drawable as? BitmapDrawable)?.bitmap
                    if(bitmap!=null&&token==generation&&dialog.isShowing){
                        currentCover=bitmap;currentThumb?.setImageBitmap(bitmap)
                        artJob=activity.lifecycleScope.launch{
                            val blurred=withContext(Dispatchers.Default){ArtworkProcessor.blurredWash(bitmap,level)}
                            if(token==generation&&dialog.isShowing)wash.setImageBitmap(blurred)
                        }
                    }
                }).build()
            artRequest=loader.enqueue(request)
        }
        fun render(){
            updateArtwork()
            val queue=OfficialSpotifySession.queueSnapshot()
            if(!first&&previous==queue)return
            first=false;previous=queue
            val scrollY=scroll.scrollY
            currentThumb=null
            body.removeAllViews()
            if(queue==null||queue.songs.isEmpty()){
                description.text="Spotify has not published a queue for this session."
                body.addView(label("Start music on this device and open the queue again.",17f,.75f,true))
                return
            }
            val index=queue.songs.indexOfFirst{it.id==queue.activeId}
            fun songRow(song:OfficialSpotifySession.Companion.QueueSong,position:String,active:Boolean){
                val row=LinearLayout(activity).apply{
                    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
                    minimumHeight=ui.dp(if(active)66 else 57)
                    setPadding(ui.dp(9),ui.dp(6),ui.dp(9),ui.dp(6))
                    if(active)background=rounded(0x20ffffff,ui.dp(14).toFloat())
                }
                if(active){
                    val thumb=ImageView(activity).apply{
                        scaleType=ImageView.ScaleType.CENTER_CROP
                        background=rounded(0x22ffffff,ui.dp(8).toFloat())
                        clipToOutline=true
                        contentDescription="Current album artwork"
                        currentCover?.let{setImageBitmap(it)}
                    }
                    currentThumb=thumb
                    row.addView(thumb,LinearLayout.LayoutParams(ui.dp(44),ui.dp(44)).apply{marginEnd=ui.dp(14)})
                }else{
                    row.addView(label(position,14f,.50f).apply{gravity=Gravity.CENTER},
                        LinearLayout.LayoutParams(ui.dp(44),-2).apply{marginEnd=ui.dp(14)})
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
                if(!active&&OfficialSpotifySession.supportsQueueJump()){
                    row.addView(action("Play"){OfficialSpotifySession.jumpToQueueItem(song.id)})
                }
                body.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(3)})
            }
            if(index>=0){
                val upcoming=queue.songs.drop(index+1)
                description.text="${upcoming.size} upcoming · Live Spotify queue"
                section(body,"Now playing")
                songRow(queue.songs[index],"♪",true)
                section(body,"Up next")
                if(upcoming.isEmpty())body.addView(label("No further tracks are exposed in this queue.",15f,.7f))
                upcoming.forEachIndexed{i,song->songRow(song,(i+1).toString(),false)}
            }else{
                description.text="Spotify published ${queue.songs.size} items; current position is unavailable."
                section(body,"Published queue")
                queue.songs.forEachIndexed{i,song->songRow(song,(i+1).toString(),false)}
            }
            scroll.post{scroll.scrollTo(0,scrollY)}
        }
        val refresh=object:Runnable{
            override fun run(){if(dialog.isShowing){render();handler.postDelayed(this,2000L)}}
        }
        dialog.setOnDismissListener{
            handler.removeCallbacks(refresh)
            generation++;artRequest?.dispose();artJob?.cancel();loader.shutdown()
            currentCover=null;currentThumb=null;wash.setImageDrawable(null)
            activity.keepAlive();activity.reassertImmersiveIfEnabled()
        }
        dialog.show()
        dialog.window?.setDimAmount(.20f)
        dialog.applyCardSize(activity,.78f)
        render();handler.postDelayed(refresh,2000L)
    }
}
