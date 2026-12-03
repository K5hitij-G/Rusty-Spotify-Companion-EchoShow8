import dev.rusty.app.CompanionLrc
import dev.rusty.app.CompanionTrack
import dev.rusty.app.LyricLine
fun main() {
    check(CompanionLrc.parse("[00:01.2] One\n[00:02.03][00:04.004] Two") == listOf(LyricLine(1200,"One"), LyricLine(2030,"Two"), LyricLine(4004,"Two")))
    check(CompanionLrc.parse("[offset:-200]\n[00:00.10] Start\n[01:00] End") == listOf(LyricLine(0,"Start"), LyricLine(59800,"End")))
    check(CompanionLrc.parse("[ar:Test]\nplain line").isEmpty())
    check(CompanionLrc.parse("[00:02.0] second\n[00:01.0] first").first().words == "first")
    check(CompanionTrack.key("track") == CompanionTrack.key("track"))
    check(CompanionTrack.key("track") != CompanionTrack.key("track2"))
    check(CompanionTrack.key("track").length == 64)
    println("PASS: 7 LRC parser and track-key checks")
}
