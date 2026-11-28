package com.shiguang.book;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.speech.tts.*;
import org.json.*;
import java.util.*;

public class PlaybackService extends Service {
  public interface Listener { void changed(JSONObject state); }
  public final class LocalBinder extends Binder { public PlaybackService service(){return PlaybackService.this;} }
  private final Handler handler=new Handler(Looper.getMainLooper());
  private final LocalBinder binder=new LocalBinder();
  private Listener listener;
  private TextToSpeech tts;
  private boolean ready=false,playing=false,foreground=false,wantsPlay=false,resumeOnFocus=false;
  private MediaSession media;
  private AudioManager audio;
  private AudioFocusRequest focus;
  private PowerManager.WakeLock wake;
  private String[] paragraphs=new String[0];
  private int[] chapterStarts={0};
  private String[] chapterTitles={"正文"};
  private String bookId="",title="拾光听书",author="",requestId="",utterance="",error="",gender="female";
  private float rate=1,pitch=1;
  private int pos=0,offset=0,utteranceOffset=0;
  private long generation=0,anchorPosition=0,anchorTime=0,lastUi=0,lastSaved=0,sleepAt=0;
  private boolean finished=false,sleepExpired=false;
  private PlaybackTimeline timeline=new PlaybackTimeline(paragraphs,1);
  private static final int NOTICE=41;
  private static final String CHANNEL="shiguang_playback";
  private final BroadcastReceiver noisy=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){pause(true);}};
  private final Runnable sleepAction=()->{sleepAt=0;sleepExpired=true;pause(true);};
  private final Runnable ticker=new Runnable(){public void run(){if(playing){publish(false);handler.postDelayed(this,1000);}}};

  @Override public void onCreate(){
    super.onCreate();
    NotificationManager notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
    NotificationChannel channel=new NotificationChannel(CHANNEL,"听书播放",NotificationManager.IMPORTANCE_LOW);channel.setSound(null,null);channel.setShowBadge(false);channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);notifications.createNotificationChannel(channel);
    audio=(AudioManager)getSystemService(AUDIO_SERVICE);
    AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(change->{
      if(change==AudioManager.AUDIOFOCUS_LOSS){resumeOnFocus=false;pause(true);}
      else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){boolean was=playing;pause(false);resumeOnFocus=was;}
      else if(change==AudioManager.AUDIOFOCUS_GAIN&&resumeOnFocus){resumeOnFocus=false;play();}
    },handler).build();
    wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Shiguang:Speech");wake.setReferenceCounted(false);
    media=new MediaSession(this,"ShiguangBooks");media.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
    media.setCallback(new MediaSession.Callback(){
      @Override public void onPlay(){play();}
      @Override public void onPause(){pause(true);}
      @Override public void onStop(){stopPlayback();}
      @Override public void onSeekTo(long position){seekTo(position);}
      @Override public void onSkipToPrevious(){skipChapter(-1);}
      @Override public void onSkipToNext(){skipChapter(1);}
    },handler);
    media.setSessionActivity(openApp());
    IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(noisy,filter);
    try{JSONObject state=new JSONObject(getSharedPreferences("playback",0).getString("state","{}"));bookId=state.optString("bookId");title=state.optString("title",title);requestId=state.optString("requestId");pos=state.optInt("pos");offset=state.optInt("offset");finished=state.optBoolean("finished");}catch(Exception ignored){}
    tts=new TextToSpeech(this,status->{ready=status==TextToSpeech.SUCCESS;if(ready){tts.setAudioAttributes(attrs);if(wantsPlay)play();}else{error="系统语音引擎不可用，请在系统设置中启用中文文字转语音。";pause(true);}});
    tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
      @Override public void onStart(String id){}
      @Override public void onDone(String id){handler.post(()->{if(!playing||!id.equals(utterance))return;if(pos+1<paragraphs.length){pos++;offset=0;speakParagraph();}else{offset=paragraphs[pos].length();finished=true;pause(true);}});}
      @Override public void onError(String id){handler.post(()->{if(!id.equals(utterance))return;error="朗读失败，请检查系统中文语音数据。";pause(true);});}
      @Override public void onRangeStart(String id,int start,int end,int frame){handler.post(()->{if(!playing||!id.equals(utterance))return;offset=utteranceOffset+start;anchorPosition=timeline.position(pos,offset);anchorTime=SystemClock.elapsedRealtime();if(anchorTime-lastUi>400){lastUi=anchorTime;publish(false);}});}
    });
  }
  @Override public IBinder onBind(Intent intent){return binder;}
  public void setListener(Listener next){listener=next;if(next!=null)next.changed(snapshot());}
  public JSONObject snapshot(){JSONObject s=new JSONObject();try{s.put("bookId",bookId).put("title",title).put("pos",pos).put("offset",offset).put("playing",playing).put("finished",finished).put("requestId",requestId).put("sleepAt",sleepAt).put("sleepExpired",sleepExpired).put("error",error);}catch(Exception ignored){}return s;}
  public void loadAndPlay(JSONObject config){
    pause(true);sleepExpired=false;error="";
    try{
      String nextId=config.getString("bookId");JSONArray source=config.getJSONArray("paras");
      if(!bookId.equals(nextId)||paragraphs.length!=source.length()){paragraphs=new String[source.length()];for(int i=0;i<paragraphs.length;i++)paragraphs[i]=source.getString(i);}
      if(paragraphs.length==0)throw new IllegalArgumentException();
      bookId=nextId;title=config.optString("title","拾光听书");author=config.optString("author","");requestId=config.optString("requestId");
      ArrayList<Integer> starts=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
      JSONArray chapters=config.optJSONArray("chapters");
      if(chapters!=null)for(int i=0;i<chapters.length();i++){JSONObject c=chapters.getJSONObject(i);int start=c.optInt("pos",-1);if(start>=0&&start<paragraphs.length&&(starts.isEmpty()||start>starts.get(starts.size()-1))){starts.add(start);names.add(c.optString("title","正文"));}}
      if(starts.isEmpty()||starts.get(0)!=0){starts.add(0,0);names.add(0,"正文");}
      chapterStarts=new int[starts.size()];chapterTitles=names.toArray(new String[0]);for(int i=0;i<starts.size();i++)chapterStarts[i]=starts.get(i);
      pos=Math.max(0,Math.min(paragraphs.length-1,config.optInt("pos")));offset=Math.max(0,Math.min(paragraphs[pos].length(),config.optInt("offset")));
      rate=(float)Math.max(.5,Math.min(2.5,config.optDouble("rate",1)));pitch=(float)Math.max(.5,Math.min(2,config.optDouble("pitch",1)));gender=config.optString("gender","female");finished=false;timeline=new PlaybackTimeline(paragraphs,rate);play();
    }catch(Exception e){error="书籍播放数据无效，请重新打开书籍。";pause(true);}
  }
  public void play(){
    if(paragraphs.length==0)return;
    if(sleepAt>0&&System.currentTimeMillis()>=sleepAt){sleepAction.run();return;}
    if(finished){pos=0;offset=0;finished=false;}
    try{startForegroundService(new Intent(this,PlaybackService.class));ensureForeground();}catch(Exception e){error="无法启动后台播放，请回到应用后重试。";pause(true);return;}
    wantsPlay=true;if(!ready){publish(true);return;}
    if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){error="暂时无法获得音频播放权限，请稍后重试。";pause(true);return;}
    int language=tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
    if(language==TextToSpeech.LANG_MISSING_DATA||language==TextToSpeech.LANG_NOT_SUPPORTED){error="请在系统设置中安装中文文字转语音引擎或语音数据。";pause(true);return;}
    boolean matched=selectVoice();tts.setSpeechRate(rate);tts.setPitch(pitch*(matched?1f:gender.equals("male")?.84f:1.12f));
    playing=true;wantsPlay=false;media.setActive(true);if(!wake.isHeld())wake.acquire();speakParagraph();handler.removeCallbacks(ticker);handler.postDelayed(ticker,1000);
  }
  private boolean selectVoice(){
    Set<Voice> voices=tts.getVoices();if(voices==null)return false;ArrayList<Voice> candidates=new ArrayList<>();
    for(Voice voice:voices)if(voice.getLocale().getLanguage().equals("zh"))candidates.add(voice);
    candidates.sort((a,b)->{int local=Boolean.compare(a.isNetworkConnectionRequired(),b.isNetworkConnectionRequired());return local!=0?local:a.getName().compareTo(b.getName());});
    for(Voice voice:candidates){String name=voice.getName().toLowerCase(Locale.ROOT)+" "+String.valueOf(voice.getFeatures()).toLowerCase(Locale.ROOT);boolean female=name.contains("female")||name.contains("女声");boolean male=!female&&(name.matches(".*(^|[^a-z])male([^a-z]|$).*")||name.contains("男声"));if(gender.equals("male")?male:female){return tts.setVoice(voice)==TextToSpeech.SUCCESS;}}
    return false;
  }
  private void speakParagraph(){
    if(!playing)return;offset=Math.min(offset,paragraphs[pos].length());if(offset>0&&offset<paragraphs[pos].length()&&Character.isLowSurrogate(paragraphs[pos].charAt(offset)))offset--;
    utterance="book-"+(++generation);utteranceOffset=offset;anchorPosition=timeline.position(pos,offset);anchorTime=SystemClock.elapsedRealtime();
    String text=paragraphs[pos].substring(offset);if(text.isEmpty())text=" ";
    if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,utterance)==TextToSpeech.ERROR){error="朗读启动失败，请检查系统语音设置。";pause(true);return;}publish(true);
  }
  public void pause(boolean abandon){
    wantsPlay=false;resumeOnFocus=false;utterance="";playing=false;if(tts!=null)tts.stop();handler.removeCallbacks(ticker);if(wake!=null&&wake.isHeld())wake.release();
    if(abandon&&audio!=null)audio.abandonAudioFocusRequest(focus);
    if(media!=null){publish(true);if(foreground){stopForeground(STOP_FOREGROUND_DETACH);foreground=false;}}
  }
  private void stopPlayback(){setSleepTimer(0);pause(true);media.setActive(false);stopForeground(STOP_FOREGROUND_REMOVE);foreground=false;stopSelf();}
  private int chapterIndex(){int i=0;while(i+1<chapterStarts.length&&chapterStarts[i+1]<=pos)i++;return i;}
  private long chapterStart(){return timeline.position(chapterStarts[chapterIndex()],0);}
  private long chapterEnd(){int i=chapterIndex();return i+1<chapterStarts.length?timeline.position(chapterStarts[i+1],0):timeline.duration();}
  private void skipChapter(int delta){seekParagraph(chapterStarts[Math.max(0,Math.min(chapterStarts.length-1,chapterIndex()+delta))]);}
  public void seekTo(long milliseconds){boolean resume=playing;long start=chapterStart(),end=chapterEnd();int[] target=timeline.seek(start+Math.max(0,Math.min(end-start-1,milliseconds)));pause(true);pos=target[0];offset=target[1];finished=false;if(resume)play();else publish(true);}
  private void seekParagraph(int paragraph){boolean resume=playing;pause(true);pos=Math.max(0,Math.min(paragraphs.length-1,paragraph));offset=0;finished=false;if(resume)play();else publish(true);}
  public void seekBook(String id,int paragraph){if(bookId.equals(id)&&paragraphs.length>0)seekParagraph(paragraph);}
  public void seekBookOffset(String id,int paragraph,int charOffset){if(!bookId.equals(id)||paragraphs.length==0)return;boolean resume=playing;pause(true);pos=Math.max(0,Math.min(paragraphs.length-1,paragraph));offset=Math.max(0,Math.min(paragraphs[pos].length(),charOffset));if(offset>0&&offset<paragraphs[pos].length()&&Character.isLowSurrogate(paragraphs[pos].charAt(offset)))offset--;finished=false;if(resume)play();else publish(true);}
  public void setSleepTimer(long milliseconds){handler.removeCallbacks(sleepAction);sleepExpired=false;sleepAt=milliseconds>0?System.currentTimeMillis()+milliseconds:0;if(milliseconds>0)handler.postDelayed(sleepAction,milliseconds);publish(false);}
  private long positionNow(){if(!playing)return timeline.position(pos,offset);return Math.min(timeline.position(pos,paragraphs[pos].length()),anchorPosition+Math.max(0,SystemClock.elapsedRealtime()-anchorTime));}
  private void publish(boolean refreshNotification){
    if(media==null)return;
    long actions=PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS;
    media.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,chapterTitles[chapterIndex()]).putString(MediaMetadata.METADATA_KEY_ALBUM,"本章 · 预计时长").putLong(MediaMetadata.METADATA_KEY_DURATION,chapterEnd()-chapterStart()).build());
    media.setPlaybackState(new PlaybackState.Builder().setActions(actions).setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,Math.max(0,positionNow()-chapterStart()),playing?1f:0f,SystemClock.elapsedRealtime()).build());
    if(refreshNotification&&!bookId.isEmpty()&&paragraphs.length>0)((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTICE,notification());
    JSONObject state=snapshot();if(listener!=null)listener.changed(state);
    long now=SystemClock.elapsedRealtime();if(refreshNotification||now-lastSaved>5000){lastSaved=now;getSharedPreferences("playback",0).edit().putString("state",state.toString()).apply();}
  }
  private PendingIntent openApp(){return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
  private PendingIntent action(String action,int request){return PendingIntent.getService(this,request,new Intent(this,PlaybackService.class).setAction(action),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
  private Notification notification(){
    return new Notification.Builder(this,CHANNEL).setSmallIcon(com.shiguang.book.R.drawable.media_note).setContentTitle(title).setContentText(chapterTitles[chapterIndex()]).setSubText("本章 · 预计时长").setContentIntent(openApp()).setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setOngoing(playing).setCategory(Notification.CATEGORY_TRANSPORT)
      .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"上一章",action("previous",1)).build())
      .addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"暂停":"播放",action(playing?"pause":"play",2)).build())
      .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,"下一章",action("next",3)).build())
      .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"停止",action("stop",4)).build())
      .setStyle(new Notification.MediaStyle().setMediaSession(media.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();
  }
  private void ensureForeground(){if(!foreground){startForeground(NOTICE,notification());foreground=true;}}
  @Override public int onStartCommand(Intent intent,int flags,int startId){String a=intent==null?null:intent.getAction();if("play".equals(a))play();else if("pause".equals(a))pause(true);else if("previous".equals(a))skipChapter(-1);else if("next".equals(a))skipChapter(1);else if("stop".equals(a))stopPlayback();return START_NOT_STICKY;}
  @Override public void onTaskRemoved(Intent root){if(!playing)stopSelf();}
  @Override public void onDestroy(){playing=false;wantsPlay=false;utterance="";handler.removeCallbacksAndMessages(null);listener=null;try{unregisterReceiver(noisy);}catch(Exception ignored){}if(audio!=null)audio.abandonAudioFocusRequest(focus);if(wake!=null&&wake.isHeld())wake.release();if(media!=null){media.setActive(false);media.release();}if(tts!=null){tts.stop();tts.shutdown();}stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
