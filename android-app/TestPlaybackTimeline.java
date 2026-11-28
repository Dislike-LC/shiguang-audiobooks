import com.shiguang.book.PlaybackTimeline;
public class TestPlaybackTimeline {
  static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
  public static void main(String[] args){
    String[] text={"第一段正文。","第二段继续朗读。","中文与😀字符。"};
    PlaybackTimeline normal=new PlaybackTimeline(text,1),fast=new PlaybackTimeline(text,2);
    check(normal.duration()>fast.duration(),"rate affects estimated duration");
    check(normal.seek(-100)[0]==0,"seek lower clamp");check(normal.seek(Long.MAX_VALUE)[0]==2,"seek upper clamp");
    for(int p=0;p<text.length;p++){
      check(normal.seek(normal.position(p,0))[0]==p,"paragraph boundary mapping");
      long last=-1;for(int offset=0;offset<=text[p].length();offset++){long time=normal.position(p,offset);check(time>=last,"monotonic progress");last=time;}
    }
    for(long t=0;t<normal.duration();t+=17){int[] result=normal.seek(t);check(result[1]<text[result[0]].length(),"valid text offset");check(!Character.isLowSurrogate(text[result[0]].charAt(result[1])),"seek never splits surrogate pair");}
    check(new PlaybackTimeline(new String[0],1).duration()==0,"empty timeline");
    System.out.println("PASS: estimated media timeline, rate scaling, paragraph seeking, bounds, Unicode offsets");
  }
}
