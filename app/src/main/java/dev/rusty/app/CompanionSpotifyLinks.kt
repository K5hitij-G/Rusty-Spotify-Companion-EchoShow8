package dev.rusty.app

import android.content.Intent
import android.net.Uri
import android.widget.Toast

object CompanionSpotifyLinks {
    fun home(activity: HomeActivity) {
        val intent=Intent(Intent.ACTION_VIEW,Uri.parse("spotify:home")).setPackage("com.spotify.music")
        runCatching { activity.startActivity(intent) }.onFailure { launch(activity) }
    }
    fun settings(activity: HomeActivity, section:String?=null) {
        val route=when(section) {
            "playback" -> "spotify:settings:playback"
            "account" -> "spotify:settings:account"
            "quality" -> "spotify:settings:quality"
            else -> "spotify:settings"
        }
        val intent=Intent(Intent.ACTION_VIEW,Uri.parse(route)).setPackage("com.spotify.music")
        runCatching { activity.startActivity(intent) }.onFailure { launch(activity) }
    }
    fun player(activity: HomeActivity,queue:Boolean=false) {
        if(!OfficialSpotifySession.openSessionActivity())launch(activity)
        if(queue)Toast.makeText(activity,"Queue editing is not exposed in this tablet layout. Edit on your phone using Spotify Connect.",Toast.LENGTH_LONG).show()
        else Toast.makeText(activity,"Tap the current song to view Canvas, if available.",Toast.LENGTH_LONG).show()
    }
    private fun launch(activity:HomeActivity) {
        activity.packageManager.getLaunchIntentForPackage("com.spotify.music")?.let { activity.startActivity(it) }
    }
}
