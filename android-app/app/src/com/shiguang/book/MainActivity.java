package com.shiguang.book;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.ClipData;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.EditText;
import java.io.*;
import java.util.Locale;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public class MainActivity extends Activity {
  private WebView web;
  private PlaybackService playback;
  private boolean bound=false,resumed=false;
  private JSONObject pendingPlay;
  private final java.util.concurrent.atomic.AtomicLong playbackCommand=new java.util.concurrent.atomic.AtomicLong();
  private final android.content.ServiceConnection connection=new android.content.ServiceConnection(){
    @Override public void onServiceConnected(android.content.ComponentName name,android.os.IBinder binder){playback=((PlaybackService.LocalBinder)binder).service();bound=true;playback.setListener(state->{if(resumed)sendPlaybackState(state);});if(pendingPlay!=null){JSONObject next=pendingPlay;pendingPlay=null;playback.loadAndPlay(next);}}
    @Override public void onServiceDisconnected(android.content.ComponentName name){playback=null;bound=false;}
  };
  private boolean readingImmersive=false;
  private ValueCallback<Uri[]> fileCallback;
  private final ExecutorService importer=Executors.newSingleThreadExecutor();
  private static final String ORIGIN="https://app.local/";
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    // Remove only the retired speech model/cache from experimental builds; WebView books live elsewhere.
    importer.execute(()->{
      try{
        removeRetiredSpeech(new File(getFilesDir(),"offline-kokoro-v1_1"),getFilesDir());
        removeRetiredSpeech(new File(getFilesDir(),"offline-kokoro-v1_1.staging"),getFilesDir());
        removeRetiredSpeech(new File(getCacheDir(),"speech-pcm-v2"),getCacheDir());
      }catch(IOException failure){android.util.Log.w("ShiguangCleanup","Unable to remove retired speech files",failure);}
    });
    ((android.app.NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(42);
    web=new WebView(this);
    web.setOnApplyWindowInsetsListener((v,insets)->{v.post(()->updateWebSafeInsets(insets));return insets;});
    setContentView(web);
    // Configure system UI only after the window has a content/decor view.
    web.post(()->{
      if(isFinishing()||isDestroyed()||web==null)return;
      try{configureEdgeToEdge();web.requestApplyInsets();}
      catch(RuntimeException failure){android.util.Log.e("ShiguangWindow","Unable to apply edge-to-edge styling",failure);}
    });
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setAllowFileAccess(false);
    web.getSettings().setAllowContentAccess(true);
    web.addJavascriptInterface(new SpeechBridge(),"NativeSpeech");
    web.setWebViewClient(new WebViewClient(){
      @Override public void onPageFinished(WebView v,String url){v.post(()->{if(v.getRootWindowInsets()!=null)updateWebSafeInsets(v.getRootWindowInsets());});}

      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req){
        Uri uri=req.getUrl();
        if("https".equals(uri.getScheme())&&"app.local".equals(uri.getHost())){
          String path=uri.getPath();if(path==null||path.equals("/"))path="/index.html";
          if(path.contains(".."))return blocked();
          String mime=path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":"text/html";
          try{return new WebResourceResponse(mime,"UTF-8",getAssets().open(path.substring(1)));}catch(IOException e){return blocked();}
        }
        return blocked();
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !r.getUrl().toString().startsWith(ORIGIN);}
    });
    web.setWebChromeClient(new WebChromeClient(){
      @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){
        if(fileCallback!=null)fileCallback.onReceiveValue(null);fileCallback=cb;
        chooseBooks();
        return true;
      }
      @Override public boolean onJsConfirm(WebView v,String url,String msg,JsResult result){new AlertDialog.Builder(MainActivity.this).setMessage(msg).setPositiveButton("确定",(d,w)->result.confirm()).setNegativeButton("取消",(d,w)->result.cancel()).setOnCancelListener(d->result.cancel()).show();return true;}
      @Override public boolean onJsPrompt(WebView v,String url,String msg,String def,JsPromptResult result){EditText input=new EditText(MainActivity.this);input.setText(def);input.setInputType(2);new AlertDialog.Builder(MainActivity.this).setMessage(msg).setView(input).setPositiveButton("确定",(d,w)->result.confirm(input.getText().toString())).setNegativeButton("取消",(d,w)->result.cancel()).setOnCancelListener(d->result.cancel()).show();return true;}
    });
    bindService(new Intent(this,PlaybackService.class),connection,BIND_AUTO_CREATE);
    web.loadUrl(ORIGIN);
  }
  private WebResourceResponse blocked(){return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}
  private void removeRetiredSpeech(File target,File parent) throws IOException {
    String name=target.getName();if(!name.equals("offline-kokoro-v1_1")&&!name.equals("offline-kokoro-v1_1.staging")&&!name.equals("speech-pcm-v2"))return;
    String bound=parent.getCanonicalPath()+File.separator,actual=target.getCanonicalPath();
    if(!actual.equals(bound+name))return;
    removeRetiredChild(new File(actual),actual+File.separator);
  }
  private void removeRetiredChild(File target,String bound) throws IOException {
    String actual=target.getCanonicalPath();if(!actual.equals(target.getAbsolutePath())||(!actual.equals(bound.substring(0,bound.length()-1))&&!actual.startsWith(bound)))return;
    File[] children=target.listFiles();if(children!=null)for(File child:children)removeRetiredChild(child,bound);
    if(target.exists()&&!target.delete())android.util.Log.w("ShiguangCleanup","Retired speech file could not be removed");
  }
  private void script(String js){runOnUiThread(()->{if(web!=null)web.evaluateJavascript(js,null);});}
  private void chooseBooks(){
    Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");
    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
    try{startActivityForResult(intent,40);}catch(Exception e){script("window.NativeImport.error('无法打开系统文件选择器')");if(fileCallback!=null){fileCallback.onReceiveValue(null);fileCallback=null;}}
  }
  private void readBook(Uri uri){
    String id=java.util.UUID.randomUUID().toString();
    try{
      String name="";
      try(Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
        if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);
      }
      if(name==null||name.isEmpty())throw new IOException("无法获取文件名，请将文件保存到本机后重试");
      String lower=name.toLowerCase(Locale.ROOT);
      if(!lower.endsWith(".txt")&&!lower.endsWith(".epub"))throw new IOException("请选择 TXT 或 EPUB 文件");
      script("window.NativeImport.begin("+JSONObject.quote(id)+","+JSONObject.quote(name)+")");
      try(InputStream in=getContentResolver().openInputStream(uri)){
        if(in==null)throw new IOException("文件无法读取");
        byte[] buffer=new byte[49152];int size=0,n;
        while((n=in.read(buffer))!=-1){
          if(Thread.currentThread().isInterrupted())throw new IOException("导入已中止");
          size+=n;if(size>30*1024*1024)throw new IOException("请导入 30MB 以内的书籍");
          String encoded=Base64.encodeToString(buffer,0,n,Base64.NO_WRAP);
          script("window.NativeImport.chunk("+JSONObject.quote(id)+","+JSONObject.quote(encoded)+")");
        }
      }
      script("window.NativeImport.end("+JSONObject.quote(id)+")");
    }catch(Exception e){String msg=e.getMessage();script("window.NativeImport.error("+JSONObject.quote(msg==null?"文件读取失败，请将文件保存到本机后重试":msg)+","+JSONObject.quote(id)+")");}
  }
  private void sendPlaybackState(JSONObject state){script("window.onNativePlaybackState&&window.onNativePlaybackState("+state.toString()+")");}
  @Override protected void onResume(){super.onResume();resumed=true;if(playback!=null)sendPlaybackState(playback.snapshot());}
  @Override protected void onPause(){resumed=false;super.onPause();}
  public class SpeechBridge {
    @JavascriptInterface public int batteryLevel(){android.os.BatteryManager bm=(android.os.BatteryManager)getSystemService(BATTERY_SERVICE);return bm==null?-1:bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);}
    @JavascriptInterface public void setReadingImmersive(boolean reading){runOnUiThread(()->{readingImmersive=reading;applyReadingImmersive();});}
    @JavascriptInterface public void setSleepTimer(int milliseconds){runOnUiThread(()->{if(playback!=null)playback.setSleepTimer(Math.max(0,Math.min(86400000,milliseconds)));});}
    @JavascriptInterface public void requestPlaybackState(){runOnUiThread(()->{if(playback!=null)sendPlaybackState(playback.snapshot());});}
    @JavascriptInterface public void playBook(String json){final long command=playbackCommand.incrementAndGet();importer.execute(()->{try{JSONObject config=new JSONObject(json);runOnUiThread(()->{if(command!=playbackCommand.get())return;if(playback!=null)playback.loadAndPlay(config);else pendingPlay=config;});}catch(Exception e){script("toast('无法载入播放书籍，请重试')");}});}
    @JavascriptInterface public void seekBook(String bookId,int paragraph){runOnUiThread(()->{if(playback!=null)playback.seekBook(bookId,paragraph);});}
    @JavascriptInterface public void seekBookOffset(String bookId,int paragraph,int offset){runOnUiThread(()->{if(playback!=null)playback.seekBookOffset(bookId,paragraph,offset);});}
    @JavascriptInterface public void chooseBooks(){runOnUiThread(()->MainActivity.this.chooseBooks());}
    @JavascriptInterface public void exit(){runOnUiThread(()->finish());}
    @JavascriptInterface public void stop(){playbackCommand.incrementAndGet();runOnUiThread(()->{pendingPlay=null;if(playback!=null)playback.pause(true);});}
  }
  @Override protected void onActivityResult(int request,int result,Intent data){
    super.onActivityResult(request,result,data);
    if(request!=40)return;
    if(fileCallback!=null){fileCallback.onReceiveValue(null);fileCallback=null;}
    if(result!=RESULT_OK||data==null)return;
    ArrayList<Uri> selected=new ArrayList<>();ClipData clip=data.getClipData();
    if(clip!=null){for(int i=0;i<clip.getItemCount();i++)selected.add(clip.getItemAt(i).getUri());}
    else if(data.getData()!=null)selected.add(data.getData());
    if(selected.isEmpty()){script("window.NativeImport.error('未获取到所选文件，请重试')");return;}
    for(Uri uri:selected)importer.execute(()->readBook(uri));
  }
  private void configureEdgeToEdge(){
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
    getWindow().setStatusBarColor(Color.TRANSPARENT);
    getWindow().setNavigationBarColor(Color.TRANSPARENT);
    if(android.os.Build.VERSION.SDK_INT>=29){getWindow().setStatusBarContrastEnforced(false);getWindow().setNavigationBarContrastEnforced(false);}
    if(android.os.Build.VERSION.SDK_INT>=30){
      getWindow().setDecorFitsSystemWindows(false);
      android.view.WindowInsetsController controller=getWindow().getDecorView().getWindowInsetsController();
      if(controller!=null)controller.setSystemBarsAppearance(android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
    }else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    if(android.os.Build.VERSION.SDK_INT>=28){WindowManager.LayoutParams params=getWindow().getAttributes();params.layoutInDisplayCutoutMode=android.os.Build.VERSION.SDK_INT>=30?WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS:WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;getWindow().setAttributes(params);}
  }
  private void updateWebSafeInsets(android.view.WindowInsets insets){
    if(web==null||web.getWidth()==0||web.getHeight()==0)return;
    int top=0,right=0,bottom=0,left=0;
    if(android.os.Build.VERSION.SDK_INT>=30){android.graphics.Insets safe=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());top=safe.top;right=safe.right;bottom=safe.bottom;left=safe.left;}
    else {top=insets.getSystemWindowInsetTop();right=insets.getSystemWindowInsetRight();bottom=insets.getSystemWindowInsetBottom();left=insets.getSystemWindowInsetLeft();if(android.os.Build.VERSION.SDK_INT>=28&&insets.getDisplayCutout()!=null){android.view.DisplayCutout c=insets.getDisplayCutout();top=Math.max(top,c.getSafeInsetTop());right=Math.max(right,c.getSafeInsetRight());bottom=Math.max(bottom,c.getSafeInsetBottom());left=Math.max(left,c.getSafeInsetLeft());}}
    int[] location=new int[2];web.getLocationInWindow(location);
    android.view.View decor=getWindow().getDecorView();android.graphics.Rect bounds=new android.graphics.Rect(0,0,decor.getWidth(),decor.getHeight());
    // Only forward occlusion that overlaps the WebView; older Android may already inset its content.
    top=Math.max(0,top-(location[1]-bounds.top));left=Math.max(0,left-(location[0]-bounds.left));
    right=Math.max(0,right-(bounds.right-location[0]-web.getWidth()));bottom=Math.max(0,bottom-(bounds.bottom-location[1]-web.getHeight()));
    float density=getResources().getDisplayMetrics().density;
    script("document.documentElement.style.setProperty('--native-safe-top','"+(top/density)+"px');document.documentElement.style.setProperty('--native-safe-right','"+(right/density)+"px');document.documentElement.style.setProperty('--native-safe-bottom','"+(bottom/density)+"px');document.documentElement.style.setProperty('--native-safe-left','"+(left/density)+"px');");
  }
  private void applyReadingImmersive(){
    if(android.os.Build.VERSION.SDK_INT>=30){android.view.WindowInsetsController controller=getWindow().getDecorView().getWindowInsetsController();if(controller!=null){controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);if(readingImmersive)controller.hide(android.view.WindowInsets.Type.systemBars());else controller.show(android.view.WindowInsets.Type.systemBars());}}
    else getWindow().getDecorView().setSystemUiVisibility(readingImmersive?View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    if(web!=null)web.requestApplyInsets();
  }
  @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused&&readingImmersive)applyReadingImmersive();}
  @Override public void onBackPressed(){web.evaluateJavascript("window.onAppBack&&window.onAppBack()",null);}
  @Override protected void onDestroy(){importer.shutdownNow();if(fileCallback!=null)fileCallback.onReceiveValue(null);if(playback!=null)playback.setListener(null);try{unbindService(connection);}catch(Exception ignored){}if(web!=null){web.removeJavascriptInterface("NativeSpeech");web.destroy();web=null;}super.onDestroy();}
}
