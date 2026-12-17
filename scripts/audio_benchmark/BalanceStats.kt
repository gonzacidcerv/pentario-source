package org.partituras.core
import kotlin.math.*
fun main() {
  fun output(p: PlaybackPlan): ShortArray {val s=ScorePcmSynth(p); return ShortArray((s.sampleRate*1.0).toInt()).also{s.render(it)}}
  fun stats(pcm: ShortArray, from:Double, to:Double):Pair<Int,Double> {val a=(from*22050).toInt(); val b=(to*22050).toInt(); var sum=0.0; var max=0; for(i in a until b) {val q=pcm[i].toInt(); sum+=q.toDouble()*q; max=maxOf(max,abs(q))}; return max to sqrt(sum/(b-a))}
  val ps=listOf(0,8,16,24,32,40,56,64,72,80,112)
  println("family\tpeak 0.04-.18\tRMS 0.04-.18\tRMS 0.20-.40")
  for(p in ps){val pcm=output(PlaybackPlan(listOf(ScheduledNote(60,0.0,0.85,"n",1,p,90)),emptyList(),1.0)); val (peak,head)=stats(pcm,.04,.18); val (_,tail)=stats(pcm,.20,.40); println("${InstrumentTimbres.family(p)}\t$peak\t${"%.0f".format(head)}\t${"%.0f".format(tail)}")}
  println("notes\tRMS 0.08-.20\tpeak 0.08-.20\tmaxDelta 0.08-.20")
  for(n in listOf(1,2,4,8,16,32,48)) {
    val notes=(0 until n).map{ScheduledNote(48+(it%36),0.0,0.8,"n$it",1,listOf(0,40,56)[it%3],90)}
    val pcm=output(PlaybackPlan(notes,emptyList(),1.0)); val (peak,body)=stats(pcm,.08,.20); println("$n\t${"%.0f".format(body)}\t$peak")
  }
}
