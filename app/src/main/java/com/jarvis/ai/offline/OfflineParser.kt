package com.jarvis.ai.offline
import java.util.Locale
sealed class OfflineCommand {
 object Time:OfflineCommand()
 object Date:OfflineCommand()
 data class Calculate(val expression:String):OfflineCommand()
 data class OpenApp(val name:String):OfflineCommand()
 data class OpenSettings(val target:String):OfflineCommand()
 data class Search(val query:String,val youtube:Boolean=false):OfflineCommand()
 object MultiStepUnsupported:OfflineCommand()
}
object OfflineParser {
 fun norm(s:String):String {
  val b=StringBuilder()
  s.lowercase(Locale.ROOT).forEach { c -> when {
   c in '\u09E6'..'\u09EF' -> b.append('0'+(c-'\u09E6'))
   c=='\u200c'||c=='\u200d' -> Unit
   else -> b.append(c)
  } }
  return b.toString().replace(Regex("\\s+")," ").trim()
 }
 fun parse(raw:String):OfflineCommand? {
  val s=norm(raw).trim(',', '.', '?', '!', '।')
  if(s.isBlank()) return null
  if(Regex("\\b(then|and then|after that)\\b").containsMatchIn(s)||listOf("তারপর","এরপর","তার পর","এর পর").any{s.contains(it)}) return OfflineCommand.MultiStepUnsupported
  if(listOf("what time","time now","current time","কয়টা বাজে","কটা বাজে","সময় কত","এখন কয়টা").any{s.contains(norm(it))}) return OfflineCommand.Time
  if(listOf("today date","today's date","what date","what day","আজকের তারিখ","আজ কত তারিখ","আজ কি বার","আজ কী বার").any{s.contains(norm(it))}) return OfflineCommand.Date
  val yt=Regex("^(?:search|play|watch|find)(?: for)? (.+?) (?:on|in) youtube$").find(s)
   ?: Regex("^youtube (?:search|search for) (.+)$").find(s)
  if(yt!=null) return OfflineCommand.Search(yt.groupValues[1].trim(),true)
  val open = Regex("^(?:(?:please|hey jarvis|jarvis|can you|could you) )*(?:open|launch|start|run) (?:the )?(?:app )?(.+)$").find(s)?.groupValues?.get(1)
   ?: Regex("^(?:আমার |একটু |প্লিজ )?(.+?)(?: অ্যাপটা| অ্যাপ| app)? (?:খোলো|খুলে দাও|খুলুন|খুলো|ওপেন করো|ওপেন কর|চালু করো|চালু কর|চালাও)$").find(s)?.groupValues?.get(1)
   ?: Regex("^(?:আমার |একটু )?(.+?)(?: অ্যাপটা| অ্যাপ) (?:ওপেন করো|খুলে দাও|চালু করো)$").find(s)?.groupValues?.get(1)
  if(open!=null) {
   val n=open.trim()
    .removePrefix("আমার ").removePrefix("the ")
    .removeSuffix(" app").removeSuffix(" অ্যাপ").removeSuffix(" অ্যাপটা")
    .trim()
   val setting=when(n) {
    "settings","setting","সেটিংস","সেটিং"->"settings"
    "wifi","wi-fi","wi fi","ওয়াইফাই","ওয়াই-ফাই"->"wifi"
    "bluetooth","ব্লুটুথ"->"bluetooth"
    else->null
   }
   if(setting!=null)return OfflineCommand.OpenSettings(setting)
   if(n.isNotBlank()&&n.length<=40)return OfflineCommand.OpenApp(n)
  }
  val bnYt=listOf("ইউটিউবে","ইউটিউব এ","youtube এ").firstOrNull{s.contains(it)}
  if(bnYt!=null){val q=s.replace(bnYt,"").replace(Regex("(সার্চ করো|সার্চ|দেখাও|চালাও)$"),"").trim();if(q.isNotBlank())return OfflineCommand.Search(q,true)}
  val search=Regex("^(?:search|google|look up)(?: for)? (.+)$").find(s)?.groupValues?.get(1)
   ?: Regex("^(.+?) (?:সার্চ করো|সার্চ কর|সার্চ করুন|খোঁজো|খুঁজো)$").find(s)?.groupValues?.get(1)
  if(!search.isNullOrBlank())return OfflineCommand.Search(search.trim())
  if(s.any{it.isDigit()}){
   var e=" $s "
   listOf("multiplied by" to "*","divided by" to "/","times" to "*","minus" to "-","plus" to "+","যোগ" to "+","গুণ" to "*","গুন" to "*","ভাগ" to "/","বিয়োগ" to "-").forEach{(w,o)->e=e.replace(w," $o ")}
   e=e.replace("×","*").replace("÷","/").replace(Regex("(?<=\\d)\\s*x\\s*(?=\\d)"),"*")
   e=e.replace(Regex("(?i)what is|calculate|calc|how much is|কত|কি|কী|হিসাব করো|হিসাব")," ")
   val expr=e.replace(" ","")
   if(expr.matches(Regex("[0-9+*/().-]+"))&&expr.any{it in "+-*/"})return OfflineCommand.Calculate(expr)
  }
  return null
 }
}