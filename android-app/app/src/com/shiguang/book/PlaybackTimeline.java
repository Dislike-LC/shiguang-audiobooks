package com.shiguang.book;

/** Estimated speech timing for live TTS, anchored by engine range callbacks. */
public final class PlaybackTimeline {
  private final String[] text;
  private final long[] starts;
  public PlaybackTimeline(String[] text,float rate){
    this.text=text;starts=new long[text.length+1];
    for(int i=0;i<text.length;i++)starts[i+1]=starts[i]+Math.max(400L,(long)(text[i].length()*220d/Math.max(.5f,rate)));
  }
  public long duration(){return starts[starts.length-1];}
  public long position(int paragraph,int offset){if(text.length==0)return 0;int i=Math.max(0,Math.min(text.length-1,paragraph));return starts[i]+(starts[i+1]-starts[i])*Math.max(0,Math.min(text[i].length(),offset))/Math.max(1,text[i].length());}
  public int[] seek(long milliseconds){
    if(text.length==0)return new int[]{0,0};long t=Math.max(0,Math.min(duration()-1,milliseconds));int lo=0,hi=text.length;
    while(lo+1<hi){int mid=(lo+hi)/2;if(starts[mid]<=t)lo=mid;else hi=mid;}
    int offset=(int)((t-starts[lo])*text[lo].length()/Math.max(1,starts[lo+1]-starts[lo]));
    if(offset>0&&offset<text[lo].length()&&Character.isLowSurrogate(text[lo].charAt(offset)))offset--;
    return new int[]{lo,offset};
  }
}
