package com.jarvis.ai.offline
object SafeCalculator {
 fun evaluate(expression:String):Double?=try{
  val p=Parser(expression.filterNot{it.isWhitespace()});val v=p.expr()
  if(p.i!=p.s.length||!v.isFinite())null else v
 }catch(_:Exception){null}
 fun format(v:Double)=if(v%1.0==0.0&&kotlin.math.abs(v)<1e15)v.toLong().toString()
  else java.math.BigDecimal(v).setScale(8,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
 private class Parser(val s:String){var i=0;private fun peek()=s.getOrNull(i)
  fun expr():Double{var v=term();while(peek()=='+'||peek()=='-'){val op=s[i++];val r=term();v=if(op=='+')v+r else v-r};return v}
  private fun term():Double{var v=factor();while(peek()=='*'||peek()=='/'){val op=s[i++];val r=factor();if(op=='/'&&r==0.0)error("division by zero");v=if(op=='*')v*r else v/r};return v}
  private fun factor():Double{when(peek()){ '+'->{i++;return factor()};'-'->{i++;return -factor()};'('->{i++;val v=expr();if(peek()!=')')error("missing )");i++;return v} }
   val start=i;while(peek()?.let{it.isDigit()||it=='.'}==true)i++;if(start==i)error("number expected");return s.substring(start,i).toDouble()
  }
 }
}