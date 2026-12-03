package dev.rusty.app

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.tabs.TabLayout
import kotlin.math.roundToInt

/** Shared popup appearance, using the original Rusty card and typography. */
internal class CompanionCard(val activity: HomeActivity) {
    fun dp(n: Int) = (n * activity.resources.displayMetrics.density).roundToInt()
    fun color(id: Int) = ContextCompat.getColor(activity, id)
    fun text(value: String, size: Float = 16f, muted: Boolean = false, bold: Boolean = false) =
        TextView(activity).apply {
            text = value; textSize = size
            setTextColor(color(if (muted) R.color.muted_dim else R.color.ink))
            typeface = ResourcesCompat.getFont(activity, if (bold) R.font.hanken_medium else R.font.hanken_regular)
        }
    fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    fun section(body: LinearLayout, label: String) {
        body.addView(text(label.uppercase(), 12f, true).apply { letterSpacing = .12f },
            LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(if (body.childCount == 0) 0 else 16); bottomMargin = dp(6) })
    }
    fun divider(body: LinearLayout) {
        body.addView(View(activity).apply { setBackgroundColor(color(R.color.surface_border)) },
            LinearLayout.LayoutParams(-1,dp(1)).apply { topMargin = dp(9); bottomMargin = dp(5) })
    }
    fun row(body: LinearLayout, title: String, detail: String? = null): LinearLayout {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(42) }
        val labels = column()
        labels.addView(text(title,16f,bold=true))
        if (!detail.isNullOrBlank()) labels.addView(text(detail,13f,true))
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(12) })
        body.addView(row,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6); bottomMargin=dp(6) })
        return row
    }
    fun button(label: String, action: () -> Unit): MaterialButton =
        MaterialButton(android.view.ContextThemeWrapper(activity,R.style.Theme_Rusty),null,com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label; isAllCaps = false
            typeface = ResourcesCompat.getFont(activity,R.font.hanken_medium)
            setTextColor(color(R.color.accent_fallback)); textSize=14f
            strokeColor = android.content.res.ColorStateList.valueOf(color(R.color.surface_border))
            backgroundTintList = android.content.res.ColorStateList.valueOf(color(R.color.surface_raised))
            cornerRadius=dp(10); minHeight=dp(44)
            foreground=ContextCompat.getDrawable(activity,R.drawable.bg_tv_focus)
            setOnClickListener { action() }
        }
    fun action(body: LinearLayout, title: String, detail: String?, label: String, run: () -> Unit) {
        row(body,title,detail).addView(button(label,run),LinearLayout.LayoutParams(dp(100),-2))
    }
    fun toggle(body: LinearLayout, label: String, detail: String, value: Boolean, run: (Boolean)->Unit) {
        val row=row(body,label,detail)
        val sw=SwitchMaterial(android.view.ContextThemeWrapper(activity,R.style.ThemeOverlay_Rusty_SwitchNoHalo)).apply {
            isChecked=value
            thumbTintList=ContextCompat.getColorStateList(activity,R.color.switch_thumb_tint)
            trackTintList=ContextCompat.getColorStateList(activity,R.color.switch_track_tint)
            contentDescription=label
            foreground=ContextCompat.getDrawable(activity,R.drawable.bg_tv_focus_switch)
            setOnCheckedChangeListener { _, checked -> run(checked) }
        }
        row.addView(sw,LinearLayout.LayoutParams(-2,-2))
        row.setOnClickListener { sw.isChecked=!sw.isChecked }
    }
    fun slider(): Slider = Slider(activity).apply {
        val accent = android.content.res.ColorStateList.valueOf(color(R.color.accent_fallback))
        thumbTintList = accent
        haloTintList = accent
        trackActiveTintList = accent
        trackInactiveTintList = android.content.res.ColorStateList.valueOf(color(R.color.surface_border))
        tickActiveTintList = android.content.res.ColorStateList.valueOf(color(R.color.white))
        tickInactiveTintList = android.content.res.ColorStateList.valueOf(color(R.color.muted_dim))
        labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
    }
    fun dialog(view: View, heightFraction: Float? = null): Dialog = Dialog(activity).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(view)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setCanceledOnTouchOutside(true)
        followDisplaySize(activity,heightFraction)
        matchHostSystemBars(activity)
        setOnDismissListener { activity.keepAlive(); activity.reassertImmersiveIfEnabled() }
    }
}

/** Retains the original Rusty settings shell, but binds only supported companion controls. */
object CompanionSettings {
    fun show(activity: HomeActivity, initial: SettingsTabKey?, state: () -> ReceiverDashboardState) {
        val ui=CompanionCard(activity)
        val audio=activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val root=activity.layoutInflater.inflate(R.layout.companion_settings_card,null) as LinearLayout
        val tabs=root.findViewById<TabLayout>(R.id.settingsTabs)
        val container=root.findViewById<FrameLayout>(R.id.settingsPanelContainer)
        val scroll=root.findViewById<NestedScrollView>(R.id.companionSettingsScroll)
        val footer=root.findViewById<LinearLayout>(R.id.companionSettingsFooter)
        val dialog=ui.dialog(root,.87f)
        footer.addView(ui.button("Done"){dialog.dismiss()},LinearLayout.LayoutParams(ui.dp(112),-2))
        val keys=listOf(SettingsTabKey.GENERAL,SettingsTabKey.SCREENSAVER,SettingsTabKey.SPOTIFY)
        listOf("General" to R.drawable.ic_mdi_cog,"Screensaver" to R.drawable.ic_mdi_weather_night,"Spotify" to R.drawable.ic_music_note).forEach { (name,icon) ->
            tabs.addTab(tabs.newTab().setText(name).setIcon(icon))
        }
        fun volume(body: LinearLayout) {
            val max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val row=ui.row(body,"Speaker volume","Android media volume")
            val value=ui.text("",14f,true); row.addView(value)
            fun update(){value.text="${(audio.getStreamVolume(AudioManager.STREAM_MUSIC)*100f/max).roundToInt()}%"}
            update()
            body.addView(ui.slider().apply {
                valueFrom=0f; valueTo=max.toFloat(); stepSize=1f; this.value=audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                contentDescription="Speaker volume"
                isTickVisible=false
                addOnChangeListener { _, v, fromUser -> if(fromUser){audio.setStreamVolume(AudioManager.STREAM_MUSIC,v.roundToInt(),0);update()} }
            },LinearLayout.LayoutParams(-1,-2))
        }
        fun render(key: SettingsTabKey) {
            container.removeAllViews()
            scroll.scrollTo(0,0)
            val body=ui.column().apply { setPadding(ui.dp(8),ui.dp(6),ui.dp(8),ui.dp(12)) }
            container.addView(body,FrameLayout.LayoutParams(-1,-2))
            when(key) {
                SettingsTabKey.SCREENSAVER -> {
                    ui.section(body,"Appearance")
                    val themes=listOf(ScreensaverThemeId.CLOCK,ScreensaverThemeId.OLED,ScreensaverThemeId.VISUALIZER)
                    val group=LinearLayout(activity).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
                    val choices=mutableListOf<MaterialButton>()
                    fun mark(selected:ScreensaverThemeId){
                        choices.forEachIndexed { index, b ->
                            val active=themes[index]==selected
                            b.isSelected=active
                            b.setTextColor(ui.color(if(active)R.color.accent_fallback else R.color.ink))
                            b.strokeColor=android.content.res.ColorStateList.valueOf(ui.color(if(active)R.color.accent_fallback else R.color.surface_border))
                            b.backgroundTintList=android.content.res.ColorStateList.valueOf(ui.color(if(active)R.color.accent_chip_fill else R.color.surface_raised))
                        }
                    }
                    themes.forEachIndexed { i, theme ->
                        val choice=ui.button(listOf("Album gradient","OLED","Visualizer")[i]){
                                if(theme==ScreensaverThemeId.VISUALIZER){dialog.dismiss();activity.enableCompanionVisualizer()}
                                else { activity.applyScreensaverTheme(theme); mark(theme) }
                        }.apply {
                            minWidth=0; minimumWidth=0; minHeight=ui.dp(48)
                            setPadding(ui.dp(4),ui.dp(4),ui.dp(4),ui.dp(4))
                            gravity=Gravity.CENTER
                            contentDescription=listOf("Album gradient","OLED","Visualizer")[i]
                        }
                        choices.add(choice)
                        group.addView(choice,LinearLayout.LayoutParams(0,-2,1f).apply {
                            marginStart=ui.dp(if(i==0)0 else 6);marginEnd=ui.dp(if(i==themes.lastIndex)0 else 6)
                        })
                    }
                    mark(activity.currentScreensaverThemeId)
                    body.addView(group,LinearLayout.LayoutParams(-1,-2).apply { topMargin=ui.dp(5);bottomMargin=ui.dp(10) })
                    body.addView(ui.text("Visualizer: live circular spectrum of device audio. Android requires audio permission; no audio is saved or sent.",13f,true),LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=ui.dp(12) })
                    ui.toggle(body,"24-hour clock","Use 24-hour time format",activity.currentIs24HourClock,activity::applyTimeFormat)
                    ui.divider(body)
                    val times=ScreensaverTimeout.ordered
                    val timeoutRow=ui.row(body,"Idle timeout","After playback is paused")
                    val timeoutLabel=ui.text(activity.currentScreensaverTimeout.label,14f,true);timeoutRow.addView(timeoutLabel)
                    body.addView(ui.slider().apply {
                        valueFrom=0f;valueTo=(times.size-1).toFloat();stepSize=1f
                        value=times.indexOf(activity.currentScreensaverTimeout).coerceAtLeast(0).toFloat()
                        contentDescription="Idle timeout"
                        addOnChangeListener { _,v,fromUser -> if(fromUser){val t=times[v.roundToInt()];activity.applyScreensaverTimeout(t);timeoutLabel.text=t.label} }
                    })
                    ui.action(body,"Preview screensaver","Keep screen on to prevent sleep","Preview"){dialog.dismiss();activity.previewCompanionScreensaver()}
                }
                SettingsTabKey.SPOTIFY -> {
                    ui.section(body,"Playback")
                    val off=state().status=="Off"
                    ui.action(body,"Spotify monitor",if(off)"Stopped" else "Monitoring official Spotify",if(off)"Start" else "Stop"){
                        if(off)activity.startReceiver() else activity.stopReceiver();dialog.dismiss()
                    }
                    volume(body)
                    ui.action(body,"Playback settings","Crossfade, Automix, gapless and autoplay","Open"){
                        dialog.dismiss();CompanionSpotifyLinks.settings(activity,"playback")
                    }
                    ui.action(body,"Account settings","Your Spotify account and plan","Open"){
                        dialog.dismiss();CompanionSpotifyLinks.settings(activity,"account")
                    }
                    ui.action(body,"Media quality","Streaming and download audio quality","Open"){
                        dialog.dismiss();CompanionSpotifyLinks.settings(activity,"quality")
                    }
                    ui.action(body,"Other Spotify settings","Choose a category","Open"){
                        dialog.dismiss();CompanionSpotifyLinks.settings(activity)
                    }
                    ui.divider(body);ui.section(body,"Display")
                    ui.action(body,"Synchronized lyrics","Lyrics supplied by LRCLIB","Lyrics"){dialog.dismiss();activity.openCompanionLyrics()}
                    ui.toggle(body,"Video loops / animated artwork","Local MP4 loops; not Spotify Canvas",activity.isCanvasEnabled,activity::setCanvasEnabled)
                    ui.action(body,"Import track video","Choose an MP4 you have permission to use (max 50 MB)","Import"){
                        dialog.dismiss();activity.importCompanionClip()
                    }
                    ui.action(body,"Spotify Canvas","View original Canvas in Spotify when available","Open"){
                        dialog.dismiss();CompanionSpotifyLinks.player(activity)
                    }
                    ui.action(body,"Notification access","Required to monitor Spotify","Manage"){activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}
                }
                else -> {
                    ui.section(body,"Behavior")
                    ui.toggle(body,"Fullscreen","Hide system bars",activity.isFullscreenEnabled,activity::setFullscreen)
                    ui.toggle(body,"Keep screen on","Prevent display from sleeping",activity.isKeepScreenOnEnabled,activity::setKeepScreenOn)
                    ui.toggle(body,"Start on boot","Start monitoring; does not open the visible app",activity.isStartOnBootEnabled,activity::setStartOnBootEnabled)
                    ui.divider(body);ui.section(body,"Device")
                    volume(body)
                    ui.action(body,"Android display","Brightness and system display options","Open"){activity.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))}
                    ui.divider(body);ui.section(body,"Appearance")
                    val prefs=activity.getSharedPreferences("spotify_receiver_prefs",Context.MODE_PRIVATE)
                    val initialBlur=ArtworkProcessor.blurLevel(prefs)
                    val blurRow=ui.row(body,"Background blur","Applies to player and lyrics backgrounds")
                    val blurValue=ui.text("$initialBlur%",14f,true)
                    blurRow.addView(blurValue)
                    body.addView(ui.slider().apply {
                        valueFrom=0f;valueTo=100f;stepSize=1f;value=initialBlur.toFloat()
                        isTickVisible=false
                        contentDescription="Background blur"
                        addOnChangeListener { _,v,fromUser ->
                            if(fromUser){
                                val level=v.roundToInt()
                                blurValue.text="$level%"
                                activity.setBackgroundBlur(level)
                            }
                        }
                    },LinearLayout.LayoutParams(-1,-2))
                    val endpoints=LinearLayout(activity).apply { orientation=LinearLayout.HORIZONTAL }
                    endpoints.addView(ui.text("Sharp",12f,true),LinearLayout.LayoutParams(0,-2,1f))
                    endpoints.addView(ui.text("Soft",12f,true).apply { gravity=Gravity.END },LinearLayout.LayoutParams(0,-2,1f))
                    body.addView(endpoints)
                }
            }
            scroll.post { scroll.scrollTo(0,0) }
        }
        tabs.addOnTabSelectedListener(object:TabLayout.OnTabSelectedListener{
            override fun onTabSelected(tab:TabLayout.Tab){render(keys[tab.position])}
            override fun onTabUnselected(tab:TabLayout.Tab){}
            override fun onTabReselected(tab:TabLayout.Tab){}
        })
        val index=keys.indexOf(initial).coerceAtLeast(0)
        render(keys[index]);tabs.getTabAt(index)?.select()
        dialog.show()
        tabs.post { tabs.setScrollPosition(index,0f,true) }
    }
}
