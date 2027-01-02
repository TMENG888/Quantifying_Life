package com.insight.quantlife;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.view.View;
import android.view.ActionMode;
import android.view.inputmethod.InputMethodManager;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.xmlpull.v1.XmlPullParser;
import android.util.Xml;

public class MainActivity extends Activity {
    private WebView web;
    private FrameLayout contentFrame;
    private String lastViewport="";
    private boolean chatViewportActive;
    private WindowInsets animatedViewportInsets;
    private final java.util.Set<android.view.WindowInsetsAnimation> viewportAnimations=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<android.view.WindowInsetsAnimation,Boolean>());
    private final Runnable settleViewportAnimation=()->{
        // Progress snapshots are transient. A cancelled/missing end callback
        // must not override current system insets on every subsequent layout.
        animatedViewportInsets=null;
        viewportAnimations.clear();
        if(!isDestroyed())fitViewport();
    };
    private void chatInputMode(boolean active){
        // One owner adjusts chat height; keep platform resizing for editors.
        if(android.os.Build.VERSION.SDK_INT<30)return;
        int mode=active?WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING:WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        int current=getWindow().getAttributes().softInputMode;
        if((current&WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)!=mode)getWindow().setSoftInputMode((current&~WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)|mode);
    }
    private final Runnable syncChatViewport=()->{
        if(web==null||isDestroyed())return;
        if(chatViewportActive){
            if(contentFrame.getScrollX()!=0||contentFrame.getScrollY()!=0)contentFrame.scrollTo(0,0);
            if(web.getScrollX()!=0||web.getScrollY()!=0)web.scrollTo(0,0);
        }
        // A focus/visibility change can arrive after Chromium's resize callback.
        // Republish the current content box, even if native layout did not change.
        lastViewport="";
        fitViewport();
    };
    private void fitViewport(){
        if(isDestroyed()||contentFrame==null||contentFrame.getWidth()==0||contentFrame.getHeight()==0)return;
        android.graphics.Rect visible=new android.graphics.Rect();
        contentFrame.getWindowVisibleDisplayFrame(visible);
        // Legacy visible frames may include the IME, or retain its old bounds.
        // Window insets use the actual keyboard boundary. Only inset overlap
        // with our frame so an already resized parent is not reduced twice.
        WindowInsets current=animatedViewportInsets!=null?animatedViewportInsets:contentFrame.getRootWindowInsets();
        if(android.os.Build.VERSION.SDK_INT>=30&&current!=null){
            android.graphics.Rect bounds=getWindowManager().getCurrentWindowMetrics().getBounds();
            android.graphics.Insets avoid=current.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            visible.set(bounds.left+avoid.left,bounds.top+avoid.top,bounds.right-avoid.right,bounds.bottom-avoid.bottom);
        }
        if(visible.isEmpty())return;
        int[] position=new int[2];contentFrame.getLocationOnScreen(position);
        // Some Android windows are already resized for the IME; others retain
        // full height. Inset only the actual overlap, never the keyboard twice.
        int left=Math.max(0,visible.left-position[0]);
        int top=Math.max(0,visible.top-position[1]);
        int right=Math.max(0,position[0]+contentFrame.getWidth()-visible.right);
        int bottom=Math.max(0,position[1]+contentFrame.getHeight()-visible.bottom);
        if(contentFrame.getPaddingLeft()!=left||contentFrame.getPaddingTop()!=top||contentFrame.getPaddingRight()!=right||contentFrame.getPaddingBottom()!=bottom){
            contentFrame.setPadding(left,top,right,bottom);
            return; // Publish the WebView size after its next layout pass.
        }
        publishViewport();
    }
    // Android already resizes the WebView for the IME. Tell the chat to use
    // that content box instead of applying a second visualViewport reduction.
    private void publishViewport(){
        if(!loaded||web==null||web.getWidth()==0||web.getHeight()==0)return;
        WindowInsets insets=animatedViewportInsets!=null?animatedViewportInsets:web.getRootWindowInsets();
        if(insets==null)return;
        boolean keyboard;
        if(android.os.Build.VERSION.SDK_INT>=30)keyboard=insets.isVisible(WindowInsets.Type.ime());
        else {
            android.graphics.Rect visible=new android.graphics.Rect();
            web.getWindowVisibleDisplayFrame(visible);
            keyboard=web.getRootView().getHeight()-visible.bottom>100*getResources().getDisplayMetrics().density;
        }
        String value="{\"resizesContent\":true,\"keyboard\":"+keyboard+",\"width\":"+web.getWidth()+",\"height\":"+web.getHeight()+"}";
        if(value.equals(lastViewport))return;
        lastViewport=value;
        web.evaluateJavascript("window.__lifeViewport="+value+";window.dispatchEvent(new Event('lifeviewportchange'))",null);
    }
    private ActionMode editorActionMode;
    @Override public void onActionModeStarted(ActionMode mode){super.onActionModeStarted(mode);editorActionMode=mode;}
    private ActionMode.Callback selectionCallback(ActionMode.Callback original){
        return new ActionMode.Callback2(){
            boolean eligible=false;
            private void update(ActionMode mode,android.view.Menu menu){
                android.view.MenuItem item=menu.findItem(0x7f0f7a01);if(item==null)item=menu.add(0,0x7f0f7a01,0,"解惑");item.setVisible(eligible);item.setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
                web.evaluateJavascript("!!(window.RecordEditor&&RecordEditor.canExplain())",value->{boolean next="true".equals(value);if(editorActionMode==mode&&next!=eligible){eligible=next;mode.invalidate();}});
            }
            @Override public boolean onCreateActionMode(ActionMode mode,android.view.Menu menu){boolean created=original.onCreateActionMode(mode,menu);if(created){editorActionMode=mode;update(mode,menu);}return created;}
            @Override public boolean onPrepareActionMode(ActionMode mode,android.view.Menu menu){boolean changed=original.onPrepareActionMode(mode,menu);update(mode,menu);return changed;}
            @Override public boolean onActionItemClicked(ActionMode mode,android.view.MenuItem item){if(item.getItemId()==0x7f0f7a01){web.evaluateJavascript("window.RecordExplain&&RecordExplain.open()",null);return true;}return original.onActionItemClicked(mode,item);}
            @Override public void onDestroyActionMode(ActionMode mode){if(editorActionMode==mode)editorActionMode=null;original.onDestroyActionMode(mode);}
            @Override public void onGetContentRect(ActionMode mode,View view,android.graphics.Rect out){if(original instanceof ActionMode.Callback2)((ActionMode.Callback2)original).onGetContentRect(mode,view,out);else super.onGetContentRect(mode,view,out);}
        };
    }
    @Override public void onActionModeFinished(ActionMode mode){if(editorActionMode==mode)editorActionMode=null;super.onActionModeFinished(mode);}
    private ActionMode readerFallbackMode;
    private final android.graphics.Rect readerSelectionRect=new android.graphics.Rect();
    // Chromium may omit ActionMode entirely for CSS multi-column selections.
    // Keep its native handles and provide an Android floating toolbar only then.
    private void readerSelection(JSONObject p){
        if(!p.optBoolean("selected")){if(readerFallbackMode!=null)readerFallbackMode.finish();return;}
        float density=getResources().getDisplayMetrics().density;
        readerSelectionRect.set((int)(p.optDouble("left")*density),(int)(p.optDouble("top")*density),(int)(p.optDouble("right")*density),(int)(p.optDouble("bottom")*density));
        if(readerFallbackMode!=null){readerFallbackMode.invalidateContentRect();return;}
        if(editorActionMode!=null)return;
        web.evaluateJavascript("!!(window.RecordEditor&&RecordEditor.canExplain())",value->{
            if(!"true".equals(value)||editorActionMode!=null)return;
            readerFallbackMode=web.startActionMode(new ActionMode.Callback2(){
                @Override public boolean onCreateActionMode(ActionMode mode,android.view.Menu menu){
                    menu.add(0,android.R.id.copy,0,"复制").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
                    menu.add(0,android.R.id.selectAll,1,"全选").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM);
                    menu.add(0,0x7f0f7a01,2,"解惑").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);return true;
                }
                @Override public boolean onPrepareActionMode(ActionMode mode,android.view.Menu menu){return false;}
                @Override public boolean onActionItemClicked(ActionMode mode,android.view.MenuItem item){
                    if(item.getItemId()==android.R.id.copy){web.evaluateJavascript("getSelection().toString()",text->{try{String selected=new org.json.JSONTokener(text).nextValue().toString();((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("",selected));web.evaluateJavascript("getSelection().removeAllRanges()",null);mode.finish();}catch(Exception ignored){}});return true;}
                    if(item.getItemId()==android.R.id.selectAll){web.evaluateJavascript("RecordEditor.selectReaderAll()",null);return true;}
                    if(item.getItemId()==0x7f0f7a01){web.evaluateJavascript("RecordExplain.open()",null);return true;}return false;
                }
                @Override public void onGetContentRect(ActionMode mode,View view,android.graphics.Rect out){out.set(readerSelectionRect);}
                @Override public void onDestroyActionMode(ActionMode mode){readerFallbackMode=null;}
            },ActionMode.TYPE_FLOATING);
        });
    }
    private Store store;
    private final java.util.concurrent.ConcurrentHashMap<String,String> readerRequests=new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> readerStopped=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private JSONObject readerChat(JSONObject p)throws Exception{
        final JSONObject turn;final JSONArray history;
        synchronized(store){turn=ReaderChatStore.begin(store.getWritableDatabase(),p);history=ReaderChatStore.history(store.getReadableDatabase(),turn.getString("recordId"),turn.getString("id"));}
        final String id=turn.getString("requestId");readerRequests.put(id,turn.getString("recordId"));
        final long[] seq={0},lastSave={0};final JSONObject[] partial={new JSONObject().put("text","")};
        event("readerExplain",ReaderChatStore.visible(turn));
        try{
            JSONObject result=ReaderExplain.ask(this,ReaderChatStore.request(turn,history),snapshot->{
                partial[0]=snapshot;long now=System.currentTimeMillis();long current=++seq[0];
                if(now-lastSave[0]>=400){synchronized(store){ReaderChatStore.checkpoint(store.getWritableDatabase(),turn,snapshot,"streaming","",current);}lastSave[0]=now;}
                JSONObject visible=ReaderChatStore.visible(turn);visible.put("result",snapshot).put("status","streaming").put("seq",current);event("readerExplain",visible);
            });
            if(readerStopped.contains(id))throw new Exception("已停止生成");JSONObject saved;synchronized(store){saved=ReaderChatStore.checkpoint(store.getWritableDatabase(),turn,result,"complete","",++seq[0]);}if(saved!=null)event("readerExplain",saved);return new JSONObject().put("turn",saved==null?JSONObject.NULL:saved);
        }catch(Exception failure){
            String status=readerStopped.contains(id)?"stopped":"failed",error=status.equals("stopped")?"已停止生成":cleanError(failure);JSONObject saved;
            synchronized(store){saved=ReaderChatStore.checkpoint(store.getWritableDatabase(),turn,partial[0],status,error,++seq[0]);}if(saved!=null)event("readerExplain",saved);return new JSONObject().put("turn",saved==null?JSONObject.NULL:saved);
        }finally{readerRequests.remove(id);readerStopped.remove(id);}
    }
    private PublicationLibrary publications;
    private TrackStore tracks;
    private boolean pendingTrackStart, pendingTrackAutomatic;
    private static boolean processMainCreated;
    private boolean startupTrackingPending, activityResumed;
    private final MapNavigation mapNavigation = new MapNavigation();
    private final Runnable startupTracking=()->{
        if(!activityResumed||!startupTrackingPending||isFinishing()||isDestroyed())return;
        startupTrackingPending=false;
        startTrackingUI(true);
    };
    private String exportLabel="备份已保存（不包含 API Key；轨迹需单独导出）";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService tasks = Executors.newFixedThreadPool(3);
    private final java.util.concurrent.ThreadPoolExecutor networkTasks=new java.util.concurrent.ThreadPoolExecutor(3,3,0,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<Runnable>(24));
    private final java.util.concurrent.ThreadPoolExecutor readerTasks=new java.util.concurrent.ThreadPoolExecutor(0,4,30,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.SynchronousQueue<Runnable>());
    // Slow tiles must never occupy workers used by mode switching or life records.
    private final ExecutorService mapTasks = Executors.newFixedThreadPool(2);
    private final ExecutorService roadTasks = Executors.newSingleThreadExecutor();
    private final ExecutorService photoTasks = Executors.newSingleThreadExecutor();
    private final ExecutorService timerTasks = Executors.newSingleThreadExecutor();
    private final ExecutorService wikiExportTasks = Executors.newSingleThreadExecutor();
    private android.database.ContentObserver photoObserver;
    private final Runnable photoChanged=()->{try{if(MainActivity.this.loaded&&TrackPhotos.enabled(this))event("trackPhotos",new JSONObject());}catch(Exception ignored){}};
    private byte[] exportBytes;
    private String pickKind = "attachment", pickRecordId="";
    private volatile String imageExportId="",captureExportId="";
    private final java.util.concurrent.atomic.AtomicBoolean imageExportBusy=new java.util.concurrent.atomic.AtomicBoolean();
    private boolean loaded;
    private Intent pendingShare;
    private static final int PICK = 10, EXPORT = 11, PICK_MAP=12, EXPORT_TRACK_FEEDBACK=13, PICK_ROADS=14, EXPORT_IMAGE=15, EXPORT_ANALYSIS=17, EXPORT_WIKI_DIAGNOSTIC=18, EXPORT_CAPTURE_FILE=19;
    private final java.util.concurrent.atomic.AtomicBoolean feedbackBusy=new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicBoolean feedbackRunning=new java.util.concurrent.atomic.AtomicBoolean();
    private volatile JSONObject feedbackStatus=new JSONObject();
    private static final int FILE_LIMIT = 12 * 1024 * 1024;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);QwenLabelingService.disable(this);
        startupTrackingPending=state==null||!processMainCreated;
        processMainCreated=true;
        if(state!=null){pendingTrackStart=state.getBoolean("pendingTrackStart");pendingTrackAutomatic=state.getBoolean("pendingTrackAutomatic");}
        if(state!=null){pickKind=state.getString("pickKind","attachment");pickRecordId=state.getString("pickRecordId","");imageExportId=state.getString("imageExportId","");captureExportId=state.getString("captureExportId","");}
        // Allow user-initiated system screenshots; never capture or upload the screen ourselves.
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store = new Store();
        publications = new PublicationLibrary(this);
        tracks = new TrackStore(this);
        getWindow().setStatusBarColor(0xfff3f5f4);
        getWindow().setNavigationBarColor(0xffffffff);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        FrameLayout frame = new FrameLayout(this){
            @Override protected void onScrollChanged(int x,int y,int oldX,int oldY){
                super.onScrollChanged(x,y,oldX,oldY);
                if(chatViewportActive&&(x!=0||y!=0)){removeCallbacks(syncChatViewport);post(syncChatViewport);}
            }
            @Override public boolean requestChildRectangleOnScreen(View child,android.graphics.Rect rectangle,boolean immediate){
                // Chromium owns caret/textarea/transcript scrolling. Panning
                // their native parent would displace the fixed chat chrome.
                return !chatViewportActive&&super.requestChildRectangleOnScreen(child,rectangle,immediate);
            }
            @Override public ActionMode startActionModeForChild(View child,ActionMode.Callback callback,int type){return super.startActionModeForChild(child,selectionCallback(callback),type);}
            @Override public ActionMode startActionModeForChild(View child,ActionMode.Callback callback){return super.startActionModeForChild(child,selectionCallback(callback));}
        };
        contentFrame=frame;
        web = new WebView(this){
            @Override protected void onScrollChanged(int x,int y,int oldX,int oldY){
                super.onScrollChanged(x,y,oldX,oldY);
                // Only the transcript scrolls in chat. A retained native page
                // pan would move the toolbar and composer as one large page.
                if(chatViewportActive&&(x!=0||y!=0)){removeCallbacks(syncChatViewport);post(syncChatViewport);}
            }
            @Override public ActionMode startActionMode(ActionMode.Callback callback,int type){return super.startActionMode(selectionCallback(callback),type);}
            @Override public ActionMode startActionMode(ActionMode.Callback callback){return super.startActionMode(selectionCallback(callback));}
        };
        frame.addView(web, new FrameLayout.LayoutParams(-1,-1));
        frame.setOnApplyWindowInsetsListener((v,insets)-> {
            v.post(this::fitViewport);
            return insets.consumeSystemWindowInsets();
        });
        frame.getViewTreeObserver().addOnGlobalLayoutListener(this::fitViewport);
        if(android.os.Build.VERSION.SDK_INT>=30)frame.setWindowInsetsAnimationCallback(new android.view.WindowInsetsAnimation.Callback(android.view.WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE){
            @Override public void onPrepare(android.view.WindowInsetsAnimation animation){viewportAnimations.add(animation);main.removeCallbacks(settleViewportAnimation);main.postDelayed(settleViewportAnimation,100);}
            @Override public WindowInsets onProgress(WindowInsets insets,java.util.List<android.view.WindowInsetsAnimation> running){
                boolean live=false;
                for(android.view.WindowInsetsAnimation animation:running)if(viewportAnimations.contains(animation)){live=true;break;}
                animatedViewportInsets=live?insets:null;
                if(!live)viewportAnimations.clear();
                main.removeCallbacks(settleViewportAnimation);
                if(live)main.postDelayed(settleViewportAnimation,100);
                fitViewport();
                return insets;
            }
            @Override public void onEnd(android.view.WindowInsetsAnimation animation){
                viewportAnimations.remove(animation);
                if(viewportAnimations.isEmpty()){animatedViewportInsets=null;main.removeCallbacks(settleViewportAnimation);}
                frame.post(MainActivity.this::fitViewport);
            }
        });
        setContentView(frame);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true); ws.setAllowFileAccess(false);
        ws.setSupportZoom(false); ws.setBuiltInZoomControls(false); ws.setDisplayZoomControls(false);
        ws.setAllowContentAccess(false); ws.setAllowFileAccessFromFileURLs(false); ws.setAllowUniversalAccessFromFileURLs(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.addJavascriptInterface(new Bridge(), "LifeNative");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v,String url,Bitmap favicon){loaded=false;chatViewportActive=false;animatedViewportInsets=null;viewportAnimations.clear();main.removeCallbacks(settleViewportAnimation);chatInputMode(false);lastViewport="";}
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) { return !"appassets.androidplatform.net".equals(req.getUrl().getHost()); }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                Uri uri=req.getUrl();
                if(!"appassets.androidplatform.net".equals(uri.getHost()))return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",null,new java.io.ByteArrayInputStream(new byte[0]));
                if(uri.getPath()!=null&&uri.getPath().matches("/track-photos/[0-9]{1,19}/(thumb|full)\\.jpg")){
                    try{String[] pieces=uri.getPath().split("/");byte[] image=TrackPhotos.image(MainActivity.this,pieces[2],pieces[3].equals("full.jpg"));return new WebResourceResponse("image/jpeg",null,200,"OK",java.util.Collections.singletonMap("Cache-Control","no-store"),new java.io.ByteArrayInputStream(image));}
                    catch(Exception error){return new WebResourceResponse("text/plain","UTF-8",404,"Unavailable",null,new java.io.ByteArrayInputStream(new byte[0]));}
                }
                if(uri.getPath()!=null&&uri.getPath().matches("/record-media/[a-f0-9]{64}\\.jpg")){try{return new WebResourceResponse("image/jpeg",null,new java.io.FileInputStream(RecordMedia.file(MainActivity.this,uri.getLastPathSegment().substring(0,64))));}catch(Exception e){return new WebResourceResponse("text/plain","UTF-8",404,"Not found",null,new java.io.ByteArrayInputStream(new byte[0]));}}
                String path=uri.getPath();if(path==null||!path.startsWith("/assets/")||path.contains(".."))return new WebResourceResponse("text/plain","UTF-8",404,"Not found",null,new java.io.ByteArrayInputStream(new byte[0]));
                path=path.substring(8);String mime=path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":path.endsWith(".html")?"text/html":"text/plain";
                try{return new WebResourceResponse(mime,"UTF-8",getAssets().open(path));}catch(Exception e){return new WebResourceResponse("text/plain","UTF-8",404,"Not found",null,new java.io.ByteArrayInputStream(new byte[0]));}
            }
            @Override public void onPageFinished(WebView v, String url) { loaded=true;lastViewport="";publishViewport(); if(pendingShare!=null){handleShare(pendingShare);pendingShare=null;} }
        });
        if(Intent.ACTION_SEND.equals(getIntent().getAction())||Intent.ACTION_VIEW.equals(getIntent().getAction())) pendingShare=getIntent();
        photoObserver=new android.database.ContentObserver(main){@Override public void onChange(boolean self){main.removeCallbacks(photoChanged);main.postDelayed(photoChanged,1500);}};
        observePhotos();
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent);
        if(Intent.ACTION_MAIN.equals(intent.getAction())&&intent.hasCategory(Intent.CATEGORY_LAUNCHER)){startupTrackingPending=true;if(activityResumed)main.post(startupTracking);}
        if(loaded)handleShare(intent);else pendingShare=intent;
    }
    @Override public void onBackPressed() { web.evaluateJavascript("window.appBack && window.appBack()",value->{if(!"true".equals(value))super.onBackPressed();}); }
    private void observePhotos(){if(photoObserver==null)return;try{getContentResolver().unregisterContentObserver(photoObserver);getContentResolver().registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,true,photoObserver);}catch(SecurityException ignored){}}
    @Override protected void onResume(){super.onResume();WikiWorkPolicy.foreground(true);activityResumed=true;main.post(startupTracking);if(loaded){web.requestApplyInsets();web.post(this::fitViewport);observePhotos();main.removeCallbacks(photoChanged);main.post(photoChanged);}}
    @Override protected void onPause(){WikiWorkPolicy.foreground(false);activityResumed=false;main.removeCallbacks(startupTracking);super.onPause();}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){WikiWorkPolicy.touch();return super.dispatchTouchEvent(event);}
    @Override protected void onDestroy() { mapNavigation.dismiss();main.removeCallbacks(settleViewportAnimation);viewportAnimations.clear();animatedViewportInsets=null;for(String id:readerRequests.keySet()){readerStopped.add(id);try{ReaderExplain.cancel(new JSONObject().put("requestId",id));}catch(Exception ignored){}}main.removeCallbacks(photoChanged);if(photoObserver!=null)getContentResolver().unregisterContentObserver(photoObserver);photoTasks.shutdownNow();timerTasks.shutdownNow();wikiExportTasks.shutdownNow();MapTiles.cancelRequests(); mapTasks.shutdownNow(); roadTasks.shutdownNow(); readerTasks.shutdownNow();networkTasks.shutdownNow();tasks.shutdownNow(); if(tracks!=null)tracks.close();if(publications!=null)publications.close(); if(web!=null){web.removeJavascriptInterface("LifeNative");web.destroy();} super.onDestroy(); }

    private JSONObject trackingStatus()throws Exception{
        SharedPreferences p=TrackingService.prefs(this);JSONObject s=new JSONObject();
        s.put("enabled",p.getBoolean("enabled",false));s.put("running",TrackingService.running);
        s.put("precisePermission",TrackingService.precise(this));s.put("backgroundPermission",TrackingService.background(this));
        s.put("notificationPermission",((android.app.NotificationManager)getSystemService(NOTIFICATION_SERVICE)).areNotificationsEnabled()&&(android.os.Build.VERSION.SDK_INT<33||checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED));
        s.put("locationEnabled",TrackingService.locationEnabled(this));
        s.put("resumeAfterReboot",p.getBoolean("resumeAfterReboot",false));s.put("mapConsent",p.getBoolean("mapConsent",false));s.put("lastPoint",p.getLong("lastPoint",0));
        s.put("mapProvider",p.getString("mapProvider","amap"));s.put("mapKeyConfigured",!privateSettings().optString("amapWebKey").isEmpty());
        s.put("mapMode",p.getString("mapMode","offline"));s.put("offlineMap",OfflineMap.info(this));
        String statusMessage=p.getString("message","尚未开启定位记录");
        if(statusMessage.contains("轨迹方案"))statusMessage="轨迹采用65米＋误差加权平滑 · 原始点保留";
        s.put("rejected",p.getInt("rejected",0));s.put("message",statusMessage);
        s.put("batteryRestricted",!((android.os.PowerManager)getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()));return s;
    }
    private void startTrackingUI(){startTrackingUI(false);}
    private void startTrackingUI(boolean automatic){
        if(TrackingService.running||pendingTrackStart)return;
        SharedPreferences prefs=TrackingService.prefs(this);
        if(!TrackingService.precise(this)){
            if(automatic&&prefs.getBoolean("startupLocationAsked",false)){
                prefs.edit().putString("message","需要精确定位权限，请在轨迹页继续记录并授权").apply();return;
            }
            prefs.edit().putBoolean("startupLocationAsked",true).apply();
            pendingTrackStart=true;pendingTrackAutomatic=automatic;
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},240);return;
        }
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED&&(!automatic||!prefs.getBoolean("startupNotificationAsked",false))){
            prefs.edit().putBoolean("startupNotificationAsked",true).apply();
            pendingTrackStart=true;pendingTrackAutomatic=automatic;
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},241);return;
        }
        startTrackingService();
    }
    private void startTrackingService(){
        if(TrackingService.running)return;
        try{startForegroundService(new Intent(this,TrackingService.class));}
        catch(Exception e){TrackingService.prefs(this).edit().putString("message","系统阻止启动，请在App前台重新开启").apply();}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==244){try{event("notice",new JSONObject().put("message",TrackingService.precise(this)
            ?"已允许生活记录读取前台定位":"本次未开启精确定位，仍可记录"));}catch(Exception ignored){}return;}
        if(request==243){observePhotos();try{event("trackPhotos",TrackPhotos.status(this));}catch(Exception ignored){}return;}
        if(request==240&&pendingTrackStart){boolean automatic=pendingTrackAutomatic;pendingTrackStart=false;if(TrackingService.precise(this))startTrackingUI(automatic);else TrackingService.prefs(this).edit().putString("message","未获得精确定位权限，未开始记录；可在轨迹页继续授权").apply();}
        if(request==241&&pendingTrackStart){pendingTrackStart=false;startTrackingService();}
        if(request==242){try{JSONObject notice=new JSONObject();notice.put("message",TrackingService.background(this)?"始终允许定位已开启；重启恢复仍受系统后台限制":"未授予始终允许定位，重启不能自动恢复；仍可在App前台开启记录");event("notice",notice);}catch(Exception ignored){}}
    }

    private void deliver(String id, Object data, String error) {
        main.post(()-> {try {JSONObject result=new JSONObject(); result.put("id",id);result.put("data",data);result.put("error",error==null?JSONObject.NULL:error); web.evaluateJavascript("window.nativeReply("+result.toString()+")",null);}catch(Exception ignored){}});
    }
    private void event(String name, Object data) { main.post(()->{if(!isDestroyed()&&web!=null)web.evaluateJavascript("window.nativeEvent("+JSONObject.quote(name)+","+data.toString()+")",null);}); }
    private void feedbackEvent(String state,long done,long total,String message){try{feedbackStatus=new JSONObject().put("state",state).put("done",done).put("total",total).put("message",message);event("trackFeedback",feedbackStatus);}catch(Exception ignored){}}
    private class Bridge {
        @JavascriptInterface public void chatViewport(boolean active){
            main.post(()->{
                chatViewportActive=active;
                if(web==null||isDestroyed())return;
                // The inset layout is the only owner of chat height. Prevent
                // the window also panning Chromium's focused page underneath.
                chatInputMode(active);
                web.removeCallbacks(syncChatViewport);
                if(active)web.post(syncChatViewport);
            });
        }
        @JavascriptInterface public void call(String action,String input,String id) {
            try{(action.equals("readerExplain")?readerTasks:(action.equals("meditation")||action.equals("studyTimer"))?timerTasks:action.equals("trackPhotos")?photoTasks:action.equals("trackRoadMatch")?roadTasks:action.equals("trackTile")?mapTasks:action.equals("wikiDiagnosticExportStart")?wikiExportTasks:networkAction(action)?networkTasks:tasks).execute(()->{boolean foregroundNetwork=networkAction(action)||action.equals("readerExplain");if(foregroundNetwork)WikiWorkPolicy.network(true);try{deliver(id,execute(action,new JSONObject(input)),null);}catch(Exception e){deliver(id,null,cleanError(e));}finally{if(foregroundNetwork)WikiWorkPolicy.network(false);}});}catch(java.util.concurrent.RejectedExecutionException busy){deliver(id,null,"请求较多，请稍后重试；本地保存仍可使用");}
        }
    }
    static boolean networkAction(String action){return java.util.Arrays.asList("ask","amapRequest","amapPreview","retrieveWikiEvidence","readLinks","feishuRead","articleRead","articleReader","articleStage","createIllustration","refreshIllustration").contains(action);}
    private String cleanError(Exception e) {
        String m=e.getMessage(); if(m==null)return "操作失败，请稍后重试";
        if(m.contains("Unable to resolve host"))return "无法连接模型服务，请检查网络和 API 地址";
        if(m.contains("timeout")||m.contains("timed out"))return "模型请求超时，请稍后重试";
        return m.length()>400?m.substring(0,400):m;
    }
    private JSONObject recentRoutePoint() throws Exception {
        if (!TrackingService.precise(this) || !TrackingService.locationEnabled(this)) return null;
        long now = System.currentTimeMillis();
        android.location.LocationManager manager = getSystemService(android.location.LocationManager.class);
        android.location.Location latest = null;
        if (manager != null) for (String provider : manager.getProviders(true)) {
            try {
                android.location.Location fix = manager.getLastKnownLocation(provider);
                if (!TrackStore.valid(fix) || fix.isFromMockProvider() || fix.getTime() > now
                        || now - fix.getTime() > 120000) continue;
                if (latest == null || fix.getTime() > latest.getTime()) latest = fix;
            } catch (SecurityException | IllegalArgumentException ignored) {
                // Provider or permission can change while reading the last known fix.
            }
        }
        if (!TrackingService.precise(this)) return null;
        if (latest == null) return tracks.recentRoutePoint(now);
        return new JSONObject().put("location", String.format(Locale.ROOT, "%.6f,%.6f",
                latest.getLongitude(), latest.getLatitude()));
    }
    private Object execute(String action,JSONObject p) throws Exception {
        switch(action) {
            case "openCredentialVault": {
                if (p.has("id") && !(p.opt("id") instanceof String)) throw new Exception("账号编号无效");
                String id = p.optString("id", "").trim();
                if (p.has("label") && !(p.opt("label") instanceof String)) throw new Exception("账号平台无效");
                String label = p.optString("label", "").trim();
                if (p.has("direct") && !(p.opt("direct") instanceof Boolean)) throw new Exception("账号库打开方式无效");
                boolean direct = p.optBoolean("direct", false);
                if (p.length() > (p.has("id") ? 1 : 0) + (p.has("label") ? 1 : 0) + (p.has("direct") ? 1 : 0)
                        || (direct && id.isEmpty() && label.isEmpty())
                        || (!id.isEmpty() && !id.matches("[A-Za-z0-9_-]{8,100}"))
                        || label.length() > CredentialVault.LABEL_LIMIT
                        || label.codePoints().anyMatch(Character::isISOControl))
                    throw new Exception("账号平台无效");
                main.post(() -> {
                    if (!activityResumed || isFinishing() || isDestroyed()) return;
                    Intent intent = new Intent(this, CredentialVaultActivity.class);
                    if (!id.isEmpty()) intent.putExtra(CredentialVaultActivity.OPEN_ID, id);
                    if (!label.isEmpty()) intent.putExtra(CredentialVaultActivity.OPEN_LABEL, label);
                    intent.putExtra(CredentialVaultActivity.AUTO_REVEAL, direct);
                    startActivity(intent);
                });
                return true;
            }
            case "credentialVaultMetadata": {
                JSONArray metadata = new JSONArray();
                for (CredentialVault.Entry entry : new CredentialVault(this).list()) {
                    metadata.put(new JSONObject().put("id", entry.id).put("label", entry.label));
                }
                return metadata;
            }
            case "amapRequest": {
                JSONObject request = new JSONObject(p.toString());
                request.remove("key");
                String key = privateSettings().optString("amapWebKey");
                String progressId = request.optString("progressId");
                java.util.function.Consumer<String> progress = label -> {
                    if (!progressId.matches("[A-Za-z0-9_-]{1,100}")) return;
                    try { event("mapToolProgress", new JSONObject().put("id", progressId).put("label", label)); }
                    catch (org.json.JSONException ignored) {}
                };
                if ("trip_places".equals(request.optString("operation"))) return AmapService.tripPlaces(key, request, recentRoutePoint());
                if ("route_options".equals(request.optString("operation"))) {
                    JSONObject point = request.optString("origin").trim().isEmpty() ? recentRoutePoint() : null;
                    return AmapService.routeOptions(key, request, point, progress);
                }
                if ("route".equals(request.optString("operation")) && request.optBoolean("fromCurrentLocation")) {
                    JSONObject point = recentRoutePoint();
                    if (point == null) return AmapService.routeOptions(key, request, null, progress);
                    request.put("origin", AmapService.fromGps(key, point));
                }
                return AmapService.request(key, request);
            }
            case "amapPreview": return AmapService.preview(privateSettings().optString("amapWebKey"), p);
            case "saveAmapSettings": {
                String key = p.optString("key", "").trim();
                if (key.length() > 300 || key.codePoints().anyMatch(Character::isISOControl)) throw new Exception("高德 Web 服务 Key 无效");
                JSONObject settings = privateSettings();
                if (p.optBoolean("clearKey")) settings.remove("amapWebKey");
                else if (!key.isEmpty()) settings.put("amapWebKey", key);
                encryptSettings(settings);
                return publicSettings();
            }
            case "readingPositions": return StudyBooks.positions(this);
            case "saveReadingPosition": if(store.record(p.getString("recordId"))==null)throw new Exception("记录不存在");return StudyBooks.save(this,p.getString("recordId"),p.getJSONObject("position"));
            case "copyText": {String text=p.getString("text");main.post(()->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("知时消息",text)));return true;}
            case "studyTimer": return store.studyTimer(p);
            case "meihuaTime": return MeihuaTime.snapshot(p.optLong("timestamp",System.currentTimeMillis()));
            case "personalKnowledgeRead": return PersonalKnowledgeStore.read(store.getReadableDatabase());
            case "personalKnowledgeSave": return PersonalKnowledgeStore.write(store.getWritableDatabase(),p);
            case "memoryRecordDetails": return LifeMemoryStore.recordDetails(store.getReadableDatabase(),p.getString("recordId"));
            case "retryMemoryRecord": {
                boolean queued=LifeMemoryExtraction.retryRecord(store.getWritableDatabase(),p.getString("recordId"));
                WikiBackgroundService.schedule(this);
                return queued;
            }
            case "lifeCaptureContext": return LifeCaptureStore.context(this,store.getWritableDatabase(),p,activityResumed);
            case "lifeCaptureFiles": return LifeCaptureStore.archive(this,p.getJSONArray("files"));
            case "lifeCaptureLocationPermission": {
                main.post(()->{
                    if(!activityResumed)return;
                    if(!TrackingService.precise(this))requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},244);
                    else try{event("notice",new JSONObject().put("message","生活记录已可读取前台定位"));}catch(Exception ignored){}
                });
                return true;
            }
            case "exportLifeCaptureFile": {
                JSONObject record=store.record(p.getString("recordId"));
                JSONObject capture=record==null?null:record.optJSONObject("capture");
                JSONArray files=capture==null?null:capture.optJSONArray("files");
                String id=p.getString("fileId"),name=null;
                if(files!=null)for(int i=0;i<files.length();i++){
                    JSONObject file=files.getJSONObject(i);
                    if(id.equals(file.optString("id")))name=file.optString("name","附件");
                }
                if(name==null||!LifeCaptureStore.file(this,id).isFile())throw new Exception("记录的原附件当前无法读取");
                synchronized(this){
                    if(!captureExportId.isEmpty())throw new Exception("请先完成当前附件导出");
                    captureExportId=id;
                }
                final String filename=name;
                main.post(()->{
                    try{
                        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/octet-stream");
                        intent.putExtra(Intent.EXTRA_TITLE,filename);startActivityForResult(intent,EXPORT_CAPTURE_FILE);
                    }catch(Exception error){captureExportId="";try{event("notice",new JSONObject().put("message","无法打开附件保存位置"));}catch(Exception ignored){}}
                });
                return true;
            }
            case "queueRelationshipClarification": {
                LifeMemoryExtraction.queueRelationshipReply(store.getWritableDatabase(),p.getString("questionId"),p.getString("messageId"));
                WikiBackgroundService.schedule(this);return true;
            }
            case "queueMessageMemory": LifeMemoryExtraction.onMessageSaved(store.getWritableDatabase(),p.getString("messageId"));WikiBackgroundService.schedule(this);return true;
            case "memoryReviewOptions": return LifeMemoryStore.reviewOptions(store.getReadableDatabase(),p.optString("query",""));
            case "memoryPersonProfile": return LifeMemoryStore.personProfile(store.getReadableDatabase(),p.getString("entityId"));
            case "memoryRelationGraph": return LifeMemoryStore.graph(store.getReadableDatabase());
            case "searchLifeContext": return LifeMemoryStore.search(store.getReadableDatabase(),p);
            case "readLifeSource": return LifeMemoryStore.readSource(store.getReadableDatabase(),p.getString("sourceType"),p.getString("sourceId"));
            case "verifyLifeSources": return LifeMemoryStore.verifySources(store.getReadableDatabase(),p.getJSONArray("sources"));
            case "reviewLifeMemory": return LifeMemoryStore.review(store.getWritableDatabase(),p);
            case "trackDaySummary": return tracks.daySummary(p.getString("date"));
            case "routineChains": return RoutineChainStore.execute(store.getWritableDatabase(),p);
            case "goalTasks": {
                return store.goalTasks(p);
            }
            case "meditation": return MeditationStore.execute(store.getWritableDatabase(),p,MeditationStore.clock(this));
            case "trackPhotos": return TrackPhotos.day(this,p.getString("date"));
            case "trackPhotoStatus": return TrackPhotos.status(this);
            case "trackPhotoConfig": {boolean enabled=p.getBoolean("enabled");main.post(()->{TrackPhotos.configure(this,enabled);try{event("trackPhotos",TrackPhotos.status(this));}catch(Exception ignored){}});return true;}
            case "readerSelection": {JSONObject selection=new JSONObject(p.toString());runOnUiThread(()->readerSelection(selection));return true;}
            case "dismissEditorSelection": {runOnUiThread(()->{if(editorActionMode!=null)editorActionMode.finish();if(web!=null){web.clearFocus();InputMethodManager input=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(input!=null)input.hideSoftInputFromWindow(web.getWindowToken(),0);}});return true;}
            case "saveImageSettings": {synchronized(this){JSONObject settings=privateSettings();settings.put("imageGeneration",ImageGeneration.configure(settings.optJSONObject("imageGeneration"),p.getJSONObject("settings")));encryptSettings(settings);return publicSettings();}}
            case "createIllustration": return ImageGeneration.create(this,privateSettings().optJSONObject("imageGeneration"),p);
            case "getIllustrationJobs": return ImageGeneration.jobs(this);
            case "refreshIllustration": return ImageGeneration.refresh(this,privateSettings().optJSONObject("imageGeneration"),p.getString("id"));
            case "ackIllustration": return ImageGeneration.acknowledge(this,p.getString("id"),p.optBoolean("confirmed"));
            case "pendingRecordImage": {String value=getSharedPreferences("record-image-delivery",MODE_PRIVATE).getString("pending","");return value.isEmpty()?JSONObject.NULL:new JSONObject(value);}
            case "ackRecordImage": {SharedPreferences prefs=getSharedPreferences("record-image-delivery",MODE_PRIVATE);String value=prefs.getString("pending","");if(!value.isEmpty()&&new JSONObject(value).optString("deliveryId").equals(p.optString("deliveryId")))prefs.edit().remove("pending").commit();return true;}
            case "init": {
                migratePublicationRecords();
                
                JSONObject o=new JSONObject();o.put("records",store.recordIndex());o.put("routineChains",RoutineChainStore.execute(store.getWritableDatabase(),new JSONObject()));JSONObject chat=ChatStore.get(store.getWritableDatabase(),this,null);o.put("messages",chat.getJSONArray("messages"));o.put("chatSession",chat.getJSONObject("session"));o.put("chatSessions",chat.getJSONArray("sessions"));o.put("wikiPages",new JSONArray());o.put("wikiInsights",new JSONObject().put("reports",new JSONArray()).put("reviews",new JSONArray()));WikiBackgroundService.ensureScheduled(this);o.put("settings",publicSettings());o.put("goalTasks",GoalTaskStore.execute(store.getWritableDatabase(),new JSONObject(),MeditationStore.clock(this)).getJSONArray("items"));o.put("meditation",MeditationStore.execute(store.getWritableDatabase(),new JSONObject(),MeditationStore.clock(this)));return o;
            }
            case "getWikiInsights": return WikiInsightStore.get(store.getWritableDatabase());
            case "wikiBrowse": return WikiBrowseTools.execute(store.getReadableDatabase(),p);
            case "retrieveWikiEvidence": return WikiRetrieval.search(store.getReadableDatabase(),this,p);
            case "verifyWikiSources": return WikiRetrieval.current(store.getReadableDatabase(),p.getJSONArray("sources"));
            case "setWikiDiscoveryEnabled": WikiWorkPolicy.discoveryEnabled(this,p.getBoolean("enabled"));WikiBackgroundService.schedule(this);return wikiPipeline(new JSONObject());
            case "saveWikiInsight": return WikiInsightStore.save(store.getWritableDatabase(),p.getJSONObject("report"));
            case "reviewWikiInsight": return WikiInsightStore.review(store.getWritableDatabase(),p);
            case "getAttendanceFacts": return AttendanceStatistics.query(store.getReadableDatabase(),p);
            case "getRecords": return p.optBoolean("full")?store.records():p.has("ids")?store.recordBatch(p.getJSONArray("ids")):store.recordIndex();
            case "getRecordPage": return store.recordPage(p);
            case "getRecord": {JSONObject record=store.record(p.getString("id"));if(record==null)throw new Exception("记录已不存在，请刷新后重试");return record;}
            case "searchRecords": return store.searchRecords(p.optString("query"));
            case "quantLabelStatus": return QwenLabelingService.status(this,store.getWritableDatabase());
            case "quantLabelRetry": return QwenLabelingService.retry(this,store.getWritableDatabase());
            case "getDocumentDraft": return DocumentDrafts.get(this);
            case "saveDocumentDraft": return DocumentDrafts.save(this,p.getJSONObject("draft"));
            case "clearDocumentDraft": return DocumentDrafts.clear(this,p.getString("id"));
            case "storeRecordImage": return RecordMedia.fromData(this,p.getString("data"),p.optString("name","图片"));
            case "readChatImage": return new JSONObject().put("data","data:image/jpeg;base64,"+Base64.encodeToString(
                readBytes(new java.io.FileInputStream(RecordMedia.file(this,p.getString("id"))),RecordMedia.IMAGE_LIMIT),Base64.NO_WRAP));
            case "saveRecordImage": {
                String imageId=p.getString("id");RecordImageExport.source(this,imageId);
                if(!imageExportBusy.compareAndSet(false,true))throw new Exception("图片正在保存，请稍候");
                try{
                    if(android.os.Build.VERSION.SDK_INT>=29)return RecordImageExport.toGallery(this,imageId);
                    if(!imageExportId.isEmpty())throw new Exception("请先完成或取消当前图片保存");
                    imageExportId=imageId;String name=RecordImageExport.name(imageId);
                    main.post(()->{try{Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("image/jpeg");intent.putExtra(Intent.EXTRA_TITLE,name);startActivityForResult(intent,EXPORT_IMAGE);}catch(Exception ex){imageExportId="";try{event("notice",new JSONObject().put("message","无法打开图片保存位置，请重试"));}catch(Exception ignored){}}});
                    return new JSONObject().put("saved",false).put("message","请选择图片保存位置");
                }finally{imageExportBusy.set(false);}
            }
            case "saveDocument": return store.saveDocument(p.getJSONObject("record"),p.optBoolean("allowDuplicate"),p.isNull("expectedVersion")?null:p.getLong("expectedVersion"));
            case "feishuRead": return store.feishuPreview(FeishuImport.read(this,p.getString("url")));
            case "articleRead": return ArticleImport.read(p.getString("url"));
            case "articleReader": return ArticleImport.reader(p.getString("url"));
            case "articleStage": return store.articlePreview(ArticleImport.stage(this,p.getJSONObject("snapshot")));
            case "articleCommit": return store.articleCommit(p);
            case "articleCapture": return ArticleImport.capture(this);
            case "articleOpen": {String url=ArticleImport.canonical(p.getString("url"));main.post(()->startActivityForResult(new Intent(this,ArticleReaderActivity.class).putExtra("url",url),20));return true;}
            case "feishuPending": {JSONObject s=FeishuImport.pending(this);return s==null?JSONObject.NULL:store.feishuPreview(s);}
            case "feishuDiscard": FeishuImport.clear(this,p.getString("ticket"));return true;
            case "feishuCommit": return store.feishuCommit(p);
            case "feishuOpen": {String url=FeishuImport.canonical(p.getString("url"));main.post(()->startActivityForResult(new Intent(this,FeishuReaderActivity.class).putExtra("url",url),16));return true;}
            case "saveWiki": return store.saveWiki(p.getJSONObject("page"));
            case "getWikiJob": return store.wikiJob(p.getString("id"));
            case "saveWikiJob": return store.saveWikiJob(p.getJSONObject("job"));
            case "deleteWikiJob": return store.deleteWikiJob(p.getString("id"));
            case "getWikiPages": return store.wikiPages();
            case "getWikiHome": return WikiReadStore.home(store.getReadableDatabase(),p);
            case "getWikiPage": return WikiReadStore.page(store.getReadableDatabase(),p.getString("id"));
            case "getWikiFindings": return WikiReadStore.findings(store.getReadableDatabase(),p);
            case "getWikiFinding": return WikiReadStore.finding(store.getReadableDatabase(),p.getString("key"));
            case "wikiActivity": WikiWorkPolicy.activity(p.optBoolean("busy"));return true;
            case "setWikiPaused": WikiWorkPolicy.pause(this,p.getBoolean("paused"));if(!p.getBoolean("paused"))WikiBackgroundService.schedule(this);return wikiPipeline(p);
            case "getWikiPipeline": return wikiPipeline(p);
            case "retryWikiDiscovery": throw new Exception("历史分析已停止自动处理；请在聊天中提问，助手将检索原记录回答");
            case "retryWikiEmbedding": WikiEmbedding.retry(store.getWritableDatabase(),p.optString("id"));WikiBackgroundService.schedule(this);return wikiPipeline(new JSONObject());
            case "saveWikiEmbeddingSettings": {synchronized(this){JSONObject s=privateSettings();s.put("wikiEmbedding",WikiEmbedding.configure(s.optJSONObject("wikiEmbedding"),p.getJSONObject("settings")));encryptSettings(s);WikiEmbedding.sync(store.getWritableDatabase(),s);WikiBackgroundService.schedule(this);return publicSettings();}}
            case "retryWikiJob": WikiBackgroundStore.retry(store.getWritableDatabase(),p.getString("id"),p.getLong("version"));WikiBackgroundService.schedule(this);return WikiBackgroundStore.status(store.getWritableDatabase(),new JSONObject());
            case "ackWikiNotices": WikiBackgroundStore.notices(store.getWritableDatabase(),p.getJSONArray("ids"));return true;
            case "getWikiQueue": {JSONObject pipeline=wikiPipeline(new JSONObject()),counts=pipeline.getJSONObject("counts");return new JSONObject().put("jobs",new JSONArray()).put("count",counts.optInt("pending")+counts.optInt("running")+counts.optInt("retry")+counts.optInt("failed")).put("settings",WikiAutomation.settings(this)).put("nativePipeline",true).put("pipeline",pipeline);}
            case "ackWikiQueue": return store.ackWikiQueue(p.getJSONArray("jobs"));
            case "saveWikiTopics": return store.assignTopics(p.getJSONArray("items"));
            case "queueAllWiki": return store.backfillWiki();
            case "saveWikiSettings": WikiAutomation.configure(this,p.getJSONObject("settings"));return publicSettings();
            case "deleteWiki": store.getWritableDatabase().delete("wiki_pages","id=?",new String[]{p.getString("id")});return true;
            case "applyRecordAction": return store.applyAction(p);
            case "trackDay": {JSONObject day=tracks.day(p.getString("date"));day.put("status",trackingStatus());day.put("dates",tracks.dates());return day;}
            case "trackRoadStatus": return RoadNetwork.info(this);
            case "trackRoadConfig": RoadNetwork.configure(this,p);return RoadNetwork.info(this);
            case "trackRoadMatch": return RoadNetwork.match(this,tracks.day(p.getString("date")));
            case "trackImportRoads": main.post(()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,PICK_ROADS);});return true;
            case "trackStart": main.post(this::startTrackingUI);return true;
            case "trackStop": main.post(()->{pendingTrackStart=false;startupTrackingPending=false;});TrackingService.prefs(this).edit().putBoolean("enabled",false).putString("message","已暂停记录").apply();main.post(()->stopService(new Intent(this,TrackingService.class)));return true;
            case "trackConfig": {SharedPreferences.Editor edit=TrackingService.prefs(this).edit();if(p.has("filterMode")){String filter=p.getString("filterMode");if(!filter.equals(TrackRaw.ID)&&!filter.equals(TrackVariants.ID)&&!filter.equals(TrackFusion.ID))throw new Exception("轨迹方案无效");edit.putString("filterMode",filter);}if(p.has("resumeAfterReboot"))edit.putBoolean("resumeAfterReboot",p.getBoolean("resumeAfterReboot"));if(p.has("mapConsent"))edit.putBoolean("mapConsent",p.getBoolean("mapConsent"));if(p.has("mapMode")){String mode=p.getString("mapMode");if(!mode.matches("online|offline"))throw new Exception("地图模式无效");if(mode.equals("online")&&!p.optBoolean("mapConsent"))throw new Exception("在线地图需先取得同意");edit.putString("mapMode",mode).putString("mapProvider","amap");}edit.apply();if(p.has("mapMode")||p.has("mapConsent"))MapTiles.cancelRequests();return trackingStatus();}
            case "trackDeleteDay": return tracks.deleteDay(p.getString("date"));
            case "trackMapView": return MapTiles.begin(this,p.getLong("view"),p.getString("mode"));
            case "trackTile": {String mode=p.optString("mode",TrackingService.prefs(this).getString("mapMode","offline"));if(!mode.matches("online|offline"))throw new Exception("地图模式无效");JSONObject settings=privateSettings();String provider=TrackingService.prefs(this).getString("mapProvider","amap");return MapTiles.get(this,p.getInt("z"),p.getInt("x"),p.getInt("y"),provider.equals("amap")?settings.optString("amapWebKey"):settings.optString("mapTileKey"),mode.equals("offline"),p.optLong("view",0));}
            case "trackImportMap": main.post(()->{Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType("*/*");intent.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(intent,PICK_MAP);});return true;
            case "trackSaveMap": {
                String provider=p.getString("provider");if(!provider.matches("amap|osm|carto"))throw new Exception("地图厂商无效");String key=p.optString("key").trim();if(key.length()>500)throw new Exception("地图Key过长");
                JSONObject settings=privateSettings();String settingsKey="amap".equals(provider)?"amapWebKey":"mapTileKey";if(p.optBoolean("clearKey"))settings.remove(settingsKey);else if(!key.isEmpty())settings.put(settingsKey,key);encryptSettings(settings);
                TrackingService.prefs(this).edit().putString("mapProvider",provider).putString("mapRevision",java.util.UUID.randomUUID().toString()).putBoolean("mapConsent",false).apply();return trackingStatus();
            }
            case "trackExport": {
                String date=p.getString("date");exportBytes=tracks.gpx(date,p.optBoolean("raw")).getBytes(StandardCharsets.UTF_8);exportLabel="轨迹GPX已保存，含精确位置，请妥善保管";
                main.post(()->{Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/gpx+xml");intent.putExtra(Intent.EXTRA_TITLE,(p.optBoolean("raw")?"知时原始定位-":"知时轨迹-")+date+".gpx");startActivityForResult(intent,EXPORT);});return true;
            }
            case "trackFeedbackStatus": return feedbackStatus;
            case "trackExportAll": {
                if(!feedbackBusy.compareAndSet(false,true))throw new Exception("全部定位正在导出，请稍候");
                feedbackEvent("choosing",0,0,"请选择反馈包的保存位置");
                main.post(()->{try{Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/zip");intent.putExtra(Intent.EXTRA_TITLE,"知时全部定位反馈-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+".zip");startActivityForResult(intent,EXPORT_TRACK_FEEDBACK);}catch(Exception e){feedbackBusy.set(false);feedbackEvent("failed",0,0,"无法打开保存位置，请重试");}});return true;
            }
            case "trackDiagnostics": {
                String date=p.getString("date");JSONObject diagnostic=tracks.diagnostics(date);diagnostic.put("device",new JSONObject().put("manufacturer",android.os.Build.MANUFACTURER).put("model",android.os.Build.MODEL).put("androidApi",android.os.Build.VERSION.SDK_INT));exportBytes=diagnostic.toString(2).getBytes(StandardCharsets.UTF_8);exportLabel="轨迹诊断已保存，包含原始精确位置，请妥善保管";
                main.post(()->{Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/json");intent.putExtra(Intent.EXTRA_TITLE,"知时轨迹诊断-"+date+".json");startActivityForResult(intent,EXPORT);});return true;
            }
            case "trackAppSettings": main.post(()->startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));return true;
            case "trackBackgroundPermission": if(!TrackingService.precise(this))throw new Exception("请先开启记录并允许精确定位，再申请始终允许");if(android.os.Build.VERSION.SDK_INT>=29&&!TrackingService.background(this))main.post(()->requestPermissions(new String[]{android.Manifest.permission.ACCESS_BACKGROUND_LOCATION},242));return true;
            case "trackLocationSettings": main.post(()->startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)));return true;
            case "trackBatterySettings": main.post(()->{try{startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(Exception e){startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));}});return true;
            case "saveRecord": {JSONObject input=p.getJSONObject("record");if(p.has("sourceMessageId"))input.put("_sourceMessageId",p.getString("sourceMessageId"));return store.save(input,p.optBoolean("allowDuplicate"));}
            case "deleteRecord": return store.deleteRecord(p.getString("id"));
            case "saveMessage": store.saveMessage(p.getJSONObject("message"));return true;
            case "replaceChatMessage": return store.replaceChatMessage(p);
            case "getChat": return ChatStore.get(store.getWritableDatabase(),this,p.optString("sessionId"));
            case "mountedRecord": return store.mountedRecord(p);
            case "searchChats": return ChatStore.search(store.getReadableDatabase(),p.optString("query"));
            case "newChat": return ChatStore.newSession(store.getWritableDatabase(),this);
            case "deleteChat": return ChatStore.remove(store.getWritableDatabase(),this,p.getString("sessionId"),true);
            case "saveChatMemory": return ChatStore.memory(store.getWritableDatabase(),p);
            case "clearMessages": return ChatStore.remove(store.getWritableDatabase(),this,p.optString("sessionId",ChatStore.active(store.getWritableDatabase(),this)),false);
            case "assistantPreferences": {
                synchronized(store) { return AssistantPreferences.execute(store.getWritableDatabase(),p); }
            }
            case "getSettings": return publicSettings();
            case "saveLearningGoal": {
                int goal=p.getInt("minutes");if(goal<1||goal>1440)throw new Exception("每日学习目标应为1至1440分钟");
                JSONObject settings=privateSettings();settings.put("dailyLearningGoal",goal);encryptSettings(settings);return publicSettings();
            }
            case "saveLinkSettings": {
                JSONObject settings=privateSettings(),incoming=p.getJSONObject("settings"),previous=settings.optJSONObject("linkSearch");
                String provider=incoming.optString("provider",previous==null?"exa":previous.optString("provider","tavily"));if(!provider.matches("exa|tavily"))throw new Exception("搜索服务无效");
                String key=incoming.optString("apiKey").trim();if(key.isEmpty())key=previous==null?"":previous.optString("apiKey");if(incoming.optBoolean("clearKey"))key="";
                if(key.length()>512||key.matches("(?s).*[\\r\\n].*"))throw new Exception("搜索Key格式无效");
                settings.put("linkSearch",new JSONObject().put("provider",provider).put("enabled",incoming.optBoolean("enabled")).put("apiKey",key));encryptSettings(settings);return publicSettings();
            }
            case "readLinks": {
                JSONArray urls=p.getJSONArray("urls");if(urls.length()>3)throw new Exception("每次最多读取3个链接，请分批发送");
                LinkReader reader=new LinkReader();JSONArray sources=new JSONArray();JSONObject search=DeepSeekTools.settings(privateSettings());
                if(search.optString("provider").equals("deepseek")&&!p.optBoolean("allowPaidTools"))search.put("enabled",false);
                for(int i=0;i<urls.length();i++)sources.put(reader.resolve(urls.getString(i),search));return sources;
            }
            case "saveSettings": {
                JSONObject old=privateSettings(), incoming=p.getJSONObject("settings");
                JSONObject profile=incoming.getJSONObject("profile");
                String kind=profile.getString("id");
                if(!kind.matches("[a-zA-Z0-9_-]{1,40}"))throw new Exception("配置名称无效");
                JSONObject profiles=old.optJSONObject("profiles");if(profiles==null)profiles=new JSONObject();
                JSONObject previous=profiles.optJSONObject(kind);
                String newKey=profile.optString("apiKey").trim();
                if(newKey.isEmpty())newKey=previous==null?"":previous.optString("apiKey");
                if(profile.optBoolean("clearKey"))newKey="";
                profile.put("apiKey",newKey);profile.remove("clearKey");
                String endpoint=profile.getString("baseUrl").trim().replaceAll("/+$", "");
                URL u=new URL(endpoint);if(!u.getProtocol().equals("https")&&!u.getProtocol().equals("http"))throw new Exception("API 地址必须使用 http 或 https");
                if(u.getUserInfo()!=null)throw new Exception("请勿在地址中填写密钥");
                ModelEndpoint.validate(u);profile.put("allowHttp",u.getProtocol().equals("http")&&ModelEndpoint.localHttp(u));profile.put("vision",true);
                profile.put("baseUrl",endpoint);profiles.put(kind,profile);old.put("profiles",profiles);old.put("activeProfile",kind);
                old.put("dailyLearningGoal",incoming.optInt("dailyLearningGoal",60));
                encryptSettings(old);WikiBackgroundStore.settingsChanged(store.getWritableDatabase());WikiBackgroundService.schedule(this);return publicSettings();
            }
            case "studyAssessment": {synchronized(store){return StudyAssessmentStore.execute(store.getWritableDatabase(),p);}}
            case "getReaderChat": {synchronized(store){return ReaderChatStore.list(store.getReadableDatabase(),p);}}
            case "saveReaderChatDraft": {synchronized(store){return ReaderChatStore.draft(store.getWritableDatabase(),p);}}
            case "readerExplain": return readerChat(p);
            case "cancelReaderExplain": {String request=p.optString("requestId");if(p.has("turnId")){synchronized(store){request=ReaderChatStore.requestId(store.getReadableDatabase(),p);}}if(!readerRequests.containsKey(request))return true;readerStopped.add(request);return ReaderExplain.cancel(new JSONObject().put("requestId",request));}
            case "uploadChatDocument": return ChatAttachmentFiles.upload(this,p);
            case "verifyChatAttachments": {
                JSONArray files=p.getJSONArray("files");
                if(files.length()>10)throw new Exception("附件过多");
                for(int i=0;i<files.length();i++){
                    JSONObject file=files.getJSONObject(i);
                    ChatAttachmentFiles.localFile(this,file.getString("localId"),file.getString("name"));
                }
                return true;
            }
            case "releaseChatDocument": ChatAttachmentFiles.release(p.getString("fileId"));return true;
            case "readChatDocument": {
                String name=p.getString("name");
                java.io.File file=ChatAttachmentFiles.localFile(this,p.getString("localId"),name);
                String extension=ChatAttachmentFiles.extension(name);
                if (extension.equals("pdf")) return new JSONObject().put("kind","pdf").put("name",name)
                    .put("data",Base64.encodeToString(readBytes(new java.io.FileInputStream(file),FILE_LIMIT),Base64.NO_WRAP));
                if (extension.equals("docx")) return new JSONObject().put("kind","text").put("name",name)
                    .put("text",readDocx(readBytes(new java.io.FileInputStream(file),FILE_LIMIT)));
                throw new Exception("请配置 DeepSeek 官方 API Key 解析此文件格式");
            }
            case "ask": if(p.optBoolean("automaticWiki"))WikiAutomation.reserve(this);return ask(p);
            case "pick": {
                pickKind=p.optString("kind","attachment");pickRecordId=p.optString("recordId","");String kind=pickKind;main.post(()->{Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType(kind.equals("record-image")?"image/*":"*/*");intent.addCategory(Intent.CATEGORY_OPENABLE);if(kind.equals("attachment"))intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(intent,PICK);});return true;
            }
            case "wikiDiagnosticExportStatus": return WikiDiagnosticExportManager.status(this);
            case "wikiDiagnosticExportStart": {
                JSONObject prepared=WikiDiagnosticExportManager.prepare(this);
                main.post(()->{try{if(isDestroyed())throw new IllegalStateException();Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/json");intent.putExtra(Intent.EXTRA_TITLE,prepared.getString("fileName"));startActivityForResult(intent,EXPORT_WIKI_DIAGNOSTIC);}catch(Exception error){try{event("wikiDiagnosticExport",WikiDiagnosticExportManager.failPicker(this));}catch(Exception ignored){}}});
                return prepared;
            }
            case "analysisExportStatus": return AnalysisExportManager.status(this);
            case "analysisExportStart": {
                JSONObject prepared=store.prepareAnalysisExport();
                main.post(()->{try{if(isDestroyed())throw new IllegalStateException();Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/json");intent.putExtra(Intent.EXTRA_TITLE,prepared.getString("fileName"));startActivityForResult(intent,EXPORT_ANALYSIS);}catch(Exception error){try{event("analysisExport",AnalysisExportManager.failPicker(this));}catch(Exception ignored){}}});
                return prepared;
            }
            case "export": {
                exportLabel="备份已保存（不包含 API Key；轨迹需在轨迹页单独导出）";
                JSONObject backup=new JSONObject();backup.put("format","quantlife");backup.put("version",1);backup.put("exportedAt",System.currentTimeMillis());backup.put("records",store.records());backup.put("messages",ChatStore.backupMessages(store.getReadableDatabase()));backup.put("wikiPages",store.wikiPages());backup.put("wikiInsights",WikiInsightStore.get(store.getWritableDatabase()));
                backup.put("recordMedia",RecordMedia.exportImages(this,backup.getJSONArray("records")));
                backup.put("meditationSessions",MeditationStore.export(store.getWritableDatabase()));
                backup.put("studyExams",StudyAssessmentStore.export(store.getWritableDatabase()));
                backup.put("goalTasks",GoalTaskStore.export(store.getWritableDatabase(),MeditationStore.clock(this)));
                backup.put("personalKnowledge",PersonalKnowledgeStore.read(store.getReadableDatabase()).get("data"));
                backup.put("routineChains",RoutineChainStore.export(store.getWritableDatabase()));
                exportBytes=backup.toString(2).getBytes(StandardCharsets.UTF_8);
                main.post(()->{Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/json");intent.putExtra(Intent.EXTRA_TITLE,"知时备份-"+new SimpleDateFormat("yyyyMMdd-HHmm",Locale.US).format(new Date())+".json");startActivityForResult(intent,EXPORT);});return true;
            }
            case "import": {
                JSONArray list=p.getJSONArray("records");if(list.length()>50000)throw new Exception("一次最多导入 50000 条记录");
                if(p.has("routineChains")&&p.optJSONObject("routineChains")==null)throw new Exception("作息备份格式无效");
                RecordMedia.restoreImages(this,p.optJSONArray("recordMedia"));
                SQLiteDatabase db=store.getWritableDatabase();int inserted=0,skipped=0,meditationInserted,goalTasksInserted;
                synchronized(GoalTaskStore.class){synchronized(MeditationStore.class){db.beginTransaction();try{for(int i=0;i<list.length();i++){JSONObject r=list.getJSONObject(i);if(store.has(r.getString("id"))||store.duplicate(r)){skipped++;continue;}store.save(r,false);inserted++;}meditationInserted=MeditationStore.restore(db,p.optJSONArray("meditationSessions"));goalTasksInserted=GoalTaskStore.restore(db,p.optJSONArray("goalTasks"));StudyAssessmentStore.restore(db,p.optJSONArray("studyExams"));RoutineChainStore.restore(db,p.optJSONObject("routineChains"));if(p.has("knowledgeRestore"))PersonalKnowledgeStore.write(db,p.getJSONObject("knowledgeRestore"));db.setTransactionSuccessful();}finally{db.endTransaction();}}}
                JSONObject result=new JSONObject();result.put("inserted",inserted);result.put("skipped",skipped);result.put("meditationInserted",meditationInserted);result.put("goalTasksInserted",goalTasksInserted);result.put("goalTasks",GoalTaskStore.execute(db,new JSONObject(),MeditationStore.clock(this)).getJSONArray("items"));result.put("routineChains",RoutineChainStore.execute(db,new JSONObject()));result.put("records",store.recordIndex());return result;
            }
            case "openRouteNavigation": {
                MapNavigation.Route route = new MapNavigation.Route(p);
                main.post(() -> {
                    if (activityResumed && !isFinishing() && !isDestroyed()) mapNavigation.show(this, route);
                });
                return true;
            }
            case "openUrl": {
                Uri uri=Uri.parse(p.getString("url"));if(!"https".equals(uri.getScheme())&&!"http".equals(uri.getScheme()))throw new Exception("链接格式不正确");
                main.post(()->startActivity(new Intent(Intent.ACTION_VIEW,uri)));return true;
            }
            default: throw new Exception("未知操作");
        }
    }
    private class Store extends SQLiteOpenHelper {
        @Override public void onOpen(SQLiteDatabase db){super.onOpen(db);AssistantPreferences.create(db);StudyAssessmentStore.create(db);ReaderChatStore.create(db);try{ReaderChatStore.recover(db);}catch(Exception error){throw new android.database.sqlite.SQLiteException("解惑历史恢复失败",error);}GoalTaskStore.create(db);try{StudyTimerStore.retire(db,MeditationStore.clock(MainActivity.this));}catch(Exception error){throw new android.database.sqlite.SQLiteException("旧学习计时封存失败",error);}db.execSQL("CREATE TABLE IF NOT EXISTS wiki_jobs (id TEXT PRIMARY KEY,payload TEXT NOT NULL)");WikiInsightStore.create(db);WikiClassificationService.create(db);WikiBackgroundStore.create(db);WikiReadStore.create(db);WikiRecordCatalog.create(db);WikiDiscovery.create(db);WikiEmbedding.create(db);QwenLabels.create(db);InformationUnits.create(db);LifeMemoryStore.create(db);LifeKnowledgeIndex.create(db);try{RecordIndex.migrate(db);RecordIndex.create(db);}catch(Exception e){throw new android.database.sqlite.SQLiteException("工作日志迁移失败，原始内容保留",e);}}
        Store(){super(MainActivity.this,"quantlife.db",null,4);setWriteAheadLoggingEnabled(true);}
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE records (id TEXT PRIMARY KEY,type TEXT NOT NULL,date TEXT NOT NULL,title TEXT NOT NULL,platform TEXT NOT NULL,payload TEXT NOT NULL)");
            db.execSQL("CREATE INDEX record_date ON records(date)");
            db.execSQL("CREATE TABLE messages (id TEXT PRIMARY KEY,created INTEGER NOT NULL,payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE wiki_pages (id TEXT PRIMARY KEY,payload TEXT NOT NULL)");WikiAutomation.create(db);ChatStore.create(db);
        }
        @Override public void onUpgrade(SQLiteDatabase db,int old,int next) {if(next!=4)throw new IllegalStateException("Unsupported schema migration");if(old<2)db.execSQL("CREATE TABLE IF NOT EXISTS wiki_pages (id TEXT PRIMARY KEY,payload TEXT NOT NULL)");if(old<3)WikiAutomation.create(db);if(old<4)ChatStore.create(db);}
        synchronized JSONObject mountedRecord(JSONObject p)throws Exception{
            SQLiteDatabase db=getWritableDatabase();
            return RecordMount.run(db,MainActivity.this,p,(r,version)->{
                String source=ChatEdits.sourceForReply(db,p.getString("sessionId"),p.getString("messageId"));
                if(!source.isEmpty())r.put("_sourceMessageId",source);
                return saveDocument(r,true,version);
            });
        }
        synchronized JSONObject goalTasks(JSONObject p)throws Exception{
            SQLiteDatabase db=getWritableDatabase();MeditationStore.Clock clock=MeditationStore.clock(MainActivity.this);
            if(!"batch".equals(p.optString("command"))||p.optString("chatPlanId").isEmpty())return GoalTaskStore.execute(db,p,clock);
            db.beginTransaction();
            try{
                String sid=p.getString("sessionId"),planId=p.getString("chatPlanId");
                JSONObject plan=RecordMount.message(db,sid,planId).getJSONObject("goalPlan");
                if(!"pending".equals(plan.optString("status")))throw new Exception("任务计划已变化");
                String source=ChatEdits.sourceForReply(db,sid,planId);
                if(source.isEmpty())throw new Exception("找不到任务计划的原消息");
                JSONArray commands=plan.getJSONArray("commands");
                for(int i=0;i<commands.length();i++)if(!commands.getJSONObject(i).isNull("expectedVersion"))
                    throw new Exception("该任务计划无法安全回撤");
                JSONObject result=GoalTaskStore.execute(db,new JSONObject().put("command","batch").put("commands",commands),clock);
                ChatEdits.rememberGoals(db,source,commands);
                db.setTransactionSuccessful();return result;
            }finally{db.endTransaction();}
        }
        synchronized JSONObject prepareAnalysisExport()throws Exception{return AnalysisExportManager.prepare(MainActivity.this,getWritableDatabase());}
        synchronized JSONArray wikiPages()throws Exception{JSONArray a=new JSONArray();try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM wiki_pages ORDER BY rowid DESC",null)){while(c.moveToNext())a.put(new JSONObject(c.getString(0)));}return a;}
        synchronized JSONObject saveWiki(JSONObject page)throws Exception{
            String id=page.getString("id"),topic=page.getString("topic");if(id.isEmpty()||id.length()>160||topic.trim().isEmpty()||topic.length()>100||page.getString("summary").length()>12000||page.toString().length()>500000)throw new Exception("Wiki 知识页格式无效");
            JSONArray ids=page.getJSONArray("sourceIds"),indexed=page.optJSONArray("indexSourceIds");if(indexed==null)indexed=ids;java.util.HashSet<String> valid=new java.util.HashSet<>();JSONObject versions=page.getJSONObject("sourceVersions");for(int i=0;i<indexed.length();i++){String source=indexed.getString(i);try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM records WHERE id=? AND type IN ('learning','work','work_note','idea','experience')",new String[]{source})){if(!c.moveToFirst()||new JSONObject(c.getString(0)).optLong("updatedAt")!=versions.getLong(source))throw new Exception("Wiki 来源已修改或删除，请重新整理");valid.add(source);}}
            if(ids.length()==0)throw new Exception("Wiki 必须保留来源记录");java.util.HashSet<String> compiled=new java.util.HashSet<>();for(int i=0;i<ids.length();i++){if(!valid.contains(ids.getString(i)))throw new Exception("Wiki 来源无效");compiled.add(ids.getString(i));}JSONArray concepts=page.getJSONArray("concepts");for(int i=0;i<concepts.length();i++){JSONArray refs=concepts.getJSONObject(i).getJSONArray("sourceIds");if(refs.length()==0)throw new Exception("Wiki 概念缺少来源");for(int j=0;j<refs.length();j++)if(!compiled.contains(refs.getString(j)))throw new Exception("Wiki 概念引用不存在的记录");}
            android.content.ContentValues v=new android.content.ContentValues();v.put("id",id);v.put("payload",page.toString());if(getWritableDatabase().insertWithOnConflict("wiki_pages",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new Exception("Wiki 保存失败");return page;
        }
        synchronized JSONArray recordIndex()throws Exception{return RecordIndex.list(getWritableDatabase());}
        synchronized JSONObject recordPage(JSONObject p)throws Exception{return RecordIndex.page(getWritableDatabase(),p);}
        synchronized JSONArray searchRecords(String query)throws Exception{return RecordIndex.search(getWritableDatabase(),query);}
        synchronized JSONArray recordBatch(JSONArray ids)throws Exception{if(ids.length()>500)throw new Exception("一次最多读取500条正文");JSONArray result=new JSONArray();for(int i=0;i<ids.length();i++){JSONObject r=record(ids.getString(i));if(r!=null)result.put(r);}return result;}
        synchronized JSONArray records() throws Exception {
            JSONArray list=new JSONArray();try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM records ORDER BY date DESC,rowid DESC",null)){while(c.moveToNext())list.put(new JSONObject(c.getString(0)));}return list;
        }
        synchronized boolean has(String id){try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM records WHERE id=?",new String[]{id})){return c.moveToFirst();}}
        synchronized boolean duplicate(JSONObject r)throws Exception {
            RecordCollections.normalize(r);
            try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM records WHERE type=? AND date=? AND id<>?",new String[]{r.getString("type"),r.getString("date"),r.getString("id")})){
                while(c.moveToNext()){JSONObject other=new JSONObject(c.getString(0));if("learning".equals(r.optString("type"))&&!r.optString("recordCollection").equals(other.optString("recordCollection","notes")))continue;if("work".equals(r.getString("type"))){if((r.optBoolean("attendance")||other.optBoolean("attendance"))?r.optString("date").equals(other.optString("date")):r.optString("workStart").equals(other.optString("workStart")))return true;}else if("work_note".equals(r.getString("type"))){if(r.optString("note").trim().equals(other.optString("note").trim()))return true;}else if(norm(r.optString("title")).equals(norm(other.optString("title")))&&norm(r.optString("platform")).equals(norm(other.optString("platform"))))return true;}
            }return false;
        }
        synchronized JSONObject save(JSONObject r,boolean allow) throws Exception {return saveSourced(r,allow,true);}
        private JSONObject saveSourced(JSONObject r,boolean allow,boolean preferMessage) throws Exception {
            SQLiteDatabase db=getWritableDatabase();boolean own=!db.inTransaction();if(own)db.beginTransaction();
            try{
                String sourceId=r.optString("_sourceMessageId"),id=r.optString("id");
                JSONObject before=sourceId.isEmpty()?null:record(id);
                JSONArray sources=sourceId.isEmpty()?null:ChatEdits.recordSources(db,id);
                r.remove("_sourceMessageId");
                JSONObject saved=saveImpl(r,allow);
                if(!sourceId.isEmpty()){
                    LifeMemoryStore.linkMessage(db,saved.getString("id"),sourceId);
                    if(preferMessage&&!saved.has("capture"))LifeMemoryExtraction.preferMessageSource(db,saved.getString("id"),sourceId);
                    ChatEdits.remember(db,sourceId,before,saved,sources);
                }
                JSONObject capture=saved.optJSONObject("capture");
                if(capture!=null){
                    LifeMemoryStore.linkMessage(db,saved.getString("id"),capture.optString("sourceId"));
                    LifeMemoryStore.linkMessage(db,saved.getString("id"),capture.optString("attachmentMessageId"));
                    JSONArray replies=capture.optJSONArray("replyIds");
                    if(replies!=null)for(int i=0;i<replies.length();i++)LifeMemoryStore.linkMessage(db,saved.getString("id"),replies.optString(i));
                }
                if(own)db.setTransactionSuccessful();return saved;
            }finally{if(own)db.endTransaction();}
        }
        synchronized JSONObject studyTimer(JSONObject p)throws Exception{JSONObject result=StudyTimerStore.execute(getWritableDatabase(),p,MeditationStore.clock(MainActivity.this));if(result.has("draft")){JSONObject draft=result.getJSONObject("draft"),existing=record(draft.getString("id"));result.put("draft",existing!=null?existing:DocumentDrafts.seed(MainActivity.this,draft).getJSONObject("record"));result.put("committed",existing!=null);}return result;}
        synchronized JSONObject saveDocument(JSONObject r,boolean allow,Long expected)throws Exception{RecordIndex.requireFull(r);RecordCollections.normalize(r);SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{JSONObject current=record(r.getString("id"));if(expected==null?current!=null:current==null||current.optLong("updatedAt")!=expected)throw new Exception("记录已变化，草稿已保留；请重新打开最新记录后合并，未覆盖原文");if(!r.optString("type").matches("learning|work_note|idea|experience|creation|xinyi")||!RecordMedia.hasBody(r.optString("note")))throw new Exception("请填写文字正文，图片不能代替正文");if(current!=null&&!current.getString("type").equals(r.getString("type")))throw new Exception("不能更换记录类型");JSONObject saved=saveSourced(r,allow,false);db.setTransactionSuccessful();return saved;}finally{db.endTransaction();}}
        private JSONObject articleExisting(JSONObject s)throws Exception {
            JSONArray all=records();String source=ArticleImport.canonical(s.getString("url"));for(int i=0;i<all.length();i++){JSONObject r=all.getJSONObject(i);if(!RecordCollections.learning(r))continue;try{if(ArticleImport.canonical(r.optString("url")).equals(source))return r;}catch(Exception ignored){}}return null;
        }
        synchronized JSONObject articlePreview(JSONObject s)throws Exception {JSONObject existing=articleExisting(s);return new JSONObject(s.toString()).put("existing",existing==null?JSONObject.NULL:existing);}
        synchronized JSONObject articleCommit(JSONObject p)throws Exception {
            long importedAt=System.currentTimeMillis();String importDate=new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(new Date(importedAt));JSONObject snapshot=ArticleImport.pending(MainActivity.this,p.getString("ticket"));SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
                JSONObject existing=articleExisting(snapshot);if(existing!=null){db.setTransactionSuccessful();return new JSONObject().put("record",existing).put("unchanged",true);}
                if(snapshot.getJSONArray("warnings").length()>0&&!p.optBoolean("acknowledge"))throw new Exception("请先核对导入说明与原文预览");
                String id="learning-article-"+FeishuImport.hash(snapshot.getString("url"));if(record(id)!=null)throw new Exception("导入编号已存在，请检查已有学习记录");
                JSONObject r=new JSONObject().put("id",id).put("type","learning").put("recordCollection","learning").put("date",importDate).put("importedAt",importedAt).put("durationMinutes",0).put("title",snapshot.getString("title")).put("note",snapshot.getString("note")).put("images",snapshot.getJSONArray("images")).put("url",snapshot.getString("url")).put("platform",snapshot.optString("platform","网页")).put("contentType","article").put("tags",new JSONArray()).put("source","article-import");
                r.put("articleSource",new JSONObject().put("author",snapshot.optString("author")).put("publishedAt",snapshot.optString("publishedAt")).put("method",snapshot.optString("method")).put("importedAt",importedAt).put("warnings",snapshot.getJSONArray("warnings")));
                JSONObject saved=saveDocument(r,true,null);db.setTransactionSuccessful();return new JSONObject().put("record",saved).put("unchanged",false);
            }finally{db.endTransaction();}
        }
        private JSONObject feishuExisting(JSONObject s)throws Exception {
            JSONObject found=null;JSONArray all=records();for(int i=0;i<all.length();i++){JSONObject r=all.getJSONObject(i);if(!RecordCollections.learning(r)||r.has("feishuCopy"))continue;JSONObject meta=r.optJSONObject("feishuSource");boolean match=meta!=null&&meta.optString("documentId").equals(s.getString("documentId"));
                if(!match&&!r.optString("url").isEmpty())try{String u=FeishuImport.canonical(r.getString("url"));match=u.equals(s.getString("url"))||u.equals(s.getString("requestedUrl"))||u.endsWith("/docx/"+s.getString("documentId"));}catch(Exception ignored){}
                if(match){if(found!=null)throw new Exception("已有多条记录引用这篇飞书文档，请先在学习记录中合并，未自动覆盖");found=r;}}
            return found;
        }
        synchronized JSONObject feishuPreview(JSONObject snapshot)throws Exception {
            JSONObject out=new JSONObject(snapshot.toString()),existing=feishuExisting(snapshot);out.put("existing",existing==null?JSONObject.NULL:existing);
            if(existing!=null){JSONObject meta=existing.optJSONObject("feishuSource");out.put("localChanged",meta==null||!FeishuImport.contentHash(existing).equals(meta.optString("baseline")));out.put("unchanged",FeishuImport.contentHash(existing).equals(FeishuImport.contentHash(snapshot)));}return out;
        }
        synchronized JSONObject feishuCommit(JSONObject p)throws Exception {
            synchronized(FeishuImport.class){long importedAt=System.currentTimeMillis();String importDate=new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(new Date(importedAt));JSONObject snapshot=FeishuImport.pending(MainActivity.this);if(snapshot==null||!snapshot.getString("ticket").equals(p.getString("ticket")))throw new Exception("预览已过期，请重新读取飞书文档");
                if(snapshot.getJSONArray("warnings").length()>0&&!p.optBoolean("acknowledge"))throw new Exception("请核对并确认导入限制");
                SQLiteDatabase db=getWritableDatabase();db.beginTransaction();JSONObject saved;boolean unchanged=false;try{
                    JSONObject existing=feishuExisting(snapshot);boolean copy=p.optBoolean("copy");String expected=p.optString("expectedId");
                    String targetId=(copy?"learning-feishu-copy-":"learning-feishu-")+FeishuImport.hash(copy?snapshot.getString("ticket"):snapshot.getString("documentId"));JSONObject prior=record(targetId);
                    if(copy&&prior!=null){saved=prior;unchanged=true;}
                    else if(existing!=null&&!copy&&FeishuImport.contentHash(existing).equals(FeishuImport.contentHash(snapshot))){saved=existing;unchanged=true;}
                    else {
                        if(existing!=null&&!copy){JSONObject meta=existing.optJSONObject("feishuSource");if(!expected.equals(existing.getString("id"))||p.optLong("expectedVersion",-1)!=existing.optLong("updatedAt"))throw new Exception("本地记录已变化，请重新读取预览后核对，未覆盖原文");if(meta==null||!FeishuImport.contentHash(existing).equals(meta.optString("baseline")))throw new Exception("本地笔记已修改，不能自动覆盖；可以保留本地或另存副本");}
                        if(existing==null&&!expected.isEmpty()&&!copy)throw new Exception("原记录已删除，请重新读取后导入");
                        if(existing==null&&prior!=null)throw new Exception("导入编号与现有记录冲突，请保留本地并另存副本");
                        JSONObject r=existing==null||copy?new JSONObject().put("id",targetId).put("type","learning").put("recordCollection","learning").put("date",importDate).put("importedAt",importedAt).put("durationMinutes",0).put("platform","飞书").put("contentType","article").put("tags",new JSONArray()).put("source","feishu"):new JSONObject(existing.toString());
                        r.put("title",snapshot.getString("title")).put("note",snapshot.getString("note")).put("images",snapshot.getJSONArray("images")).put("url",snapshot.getString("url"));
                        JSONObject meta=new JSONObject().put("documentId",snapshot.getString("documentId")).put("url",snapshot.getString("requestedUrl")).put("importedAt",r.optLong("importedAt",existing!=null&&existing.optJSONObject("feishuSource")!=null?existing.getJSONObject("feishuSource").optLong("importedAt",importedAt):importedAt)).put("baseline",FeishuImport.contentHash(r));
                        if(snapshot.has("documentCreatedDate"))meta.put("documentCreatedDate",snapshot.getString("documentCreatedDate")).put("documentCreatedAt",snapshot.getLong("documentCreatedAt"));
                        if(copy){r.remove("feishuSource");r.put("feishuCopy",meta);}else r.put("feishuSource",meta);
                        saved=saveImpl(r,true);
                    }db.setTransactionSuccessful();
                }finally{db.endTransaction();}
                // Keeping the staged ticket makes a lost bridge reply safely retryable.
                return new JSONObject().put("record",saved).put("unchanged",unchanged);
            }
        }
        private JSONObject saveImpl(JSONObject r,boolean allow) throws Exception {RecordIndex.requireFull(r);
            RecordCollections.normalize(r);
            SQLiteDatabase db=getWritableDatabase();
            String id=r.getString("id"),type=r.getString("type"),date=r.getString("date"),title=r.getString("title").trim();
            RecordMedia.validate(MainActivity.this,r);
            if(r.optJSONObject("learningBook")!=null)StudyBooks.validate(r.getJSONObject("learningBook"));
            if(id.isEmpty()||id.length()>100||!type.matches("learning|work|work_note|idea|experience|creation|xinyi")||!date.matches("\\d{4}-\\d{2}-\\d{2}")||title.isEmpty()||title.length()>300)throw new Exception("记录格式无效");
            parseLocal(date+"T00:00:00");
            for(String field:new String[]{"note","platform","url"}){if(r.has(field)&&!(r.get(field) instanceof String))throw new Exception("笔记、平台和链接必须是文本");if(!r.has(field))r.put(field,"");}
            if(!r.has("tags"))r.put("tags",new JSONArray());JSONArray tags=r.getJSONArray("tags");if(tags.length()>100)throw new Exception("标签过多");for(int i=0;i<tags.length();i++)if(!(tags.get(i) instanceof String))throw new Exception("标签格式无效");
            if(r.has("masteryLevel")&&!r.getString("masteryLevel").matches("unspecified|beginner|familiar|proficient"))throw new Exception("熟练度格式无效");if(r.has("evidenceType")&&!r.getString("evidenceType").matches("none|self|practice|tested"))throw new Exception("掌握证据类型无效");if(r.has("evidenceNote")&&(!(r.get("evidenceNote") instanceof String)||r.getString("evidenceNote").length()>5000))throw new Exception("掌握证据格式无效");
            double duration=r.optDouble("durationMinutes",0);if(!Double.isFinite(duration)||duration<0||duration>10080)throw new Exception("时长格式无效");
            if(type.equals("idea")||type.equals("experience")){
                String occurred=r.optString("occurredAt");boolean dateOnly=r.optString("timePrecision").equals("date")&&occurred.isEmpty();if(!dateOnly)parseLocal(occurred);
                if((!dateOnly&&!occurred.startsWith(date+"T"))||r.getString("note").trim().isEmpty()||duration!=0)throw new Exception("灵感／经验须有内容和一致的发生时间，不记录时长");
                if(!r.optString("masteryLevel","unspecified").equals("unspecified")||!r.optString("evidenceType","none").equals("none"))throw new Exception("灵感／经验不作为掌握程度证据");
                r.put("durationMinutes",0);
            }
            if(type.equals("work_note")){if(r.getString("note").trim().isEmpty()||duration!=0||!r.optString("workStart").isEmpty()||!r.optString("workEnd").isEmpty())throw new Exception("工作日志须有内容，不能夹带工时或班次");if(!r.optString("occurredAt").isEmpty()){parseLocal(r.getString("occurredAt"));if(!r.getString("occurredAt").startsWith(date+"T"))throw new Exception("日志日期与发生时间不一致");}r.put("durationMinutes",0);}
            if(type.equals("xinyi")){
                if(!RecordMedia.hasBody(r.optString("note"))||duration!=0||!r.optString("workStart").isEmpty()||!r.optString("workEnd").isEmpty()||r.has("studyTiming")||(r.optJSONArray("breaks")!=null&&r.getJSONArray("breaks").length()>0))throw new Exception("心易须有文字内容，不包含学习时长或工作班次");
                if(!r.optString("occurredAt").isEmpty()){parseLocal(r.getString("occurredAt"));if(!r.getString("occurredAt").startsWith(date+"T"))throw new Exception("心易日期与发生时间不一致");}
                if(r.has("meihuaSnapshot")&&r.optJSONObject("meihuaSnapshot")==null)throw new Exception("心易起卦快照格式无效");
                if(!r.optString("masteryLevel","unspecified").equals("unspecified")||!r.optString("evidenceType","none").equals("none"))throw new Exception("心易不作为学习掌握程度证据");
                r.put("durationMinutes",0);
            }
            if(type.equals("creation")){
                if(!RecordMedia.hasBody(r.optString("note"))||duration!=0||!r.optString("workStart").isEmpty()||!r.optString("workEnd").isEmpty()||r.has("studyTiming"))throw new Exception("创作须有文字内容，不包含学习时长或工作班次");
                if(!r.optString("occurredAt").isEmpty()){parseLocal(r.getString("occurredAt"));if(!r.getString("occurredAt").startsWith(date+"T"))throw new Exception("创作日期与发生时间不一致");}
                String platform=r.optString("creatorPlatform"),status=r.optString("creationStatus","draft"),published=r.optString("publishedUrl");
                for(String field:new String[]{"creatorPlatform","creationStatus","publishedUrl"})if(r.has(field)&&!(r.get(field) instanceof String))throw new Exception("创作平台、状态和发布链接必须为文本");
                if(platform.length()>100||!status.matches("draft|ready|published")||published.length()>4000)throw new Exception("创作平台、状态或链接格式无效");
                if(!published.isEmpty()){Uri uri=Uri.parse(published);if(!java.util.Arrays.asList("https","http").contains(uri.getScheme())||uri.getHost()==null||uri.getHost().isEmpty()||java.util.regex.Pattern.compile("[\\s\\x00-\\x1f]").matcher(published).find())throw new Exception("请填写有效的发布链接");}
                r.put("durationMinutes",0).put("creatorPlatform",platform).put("creationStatus",status).put("publishedUrl",published);
            }
            if(r.has("wikiTopics")){JSONArray topicList=r.getJSONArray("wikiTopics");if(topicList.length()>3)throw new Exception("Wiki主题过多");for(int i=0;i<topicList.length();i++)if(!(topicList.get(i) instanceof String)||topicList.getString(i).trim().length()<2||topicList.getString(i).length()>60)throw new Exception("Wiki主题元信息无效");}

            if((!allow||(type.equals("work")&&r.optBoolean("attendance")))&&duplicate(r))throw new Exception("检测到相同日期、标题、平台的重复记录");
            if(type.equals("work")&&r.optBoolean("attendance")){
                if(date.compareTo(java.time.LocalDate.now().toString())>0)throw new Exception("不能提前记录未来的上班打卡");
                if(duration!=0||!r.optString("workStart").isEmpty()||!r.optString("workEnd").isEmpty()||(r.optJSONArray("breaks")!=null&&r.getJSONArray("breaks").length()>0))throw new Exception("上班打卡不包含工时和休息时间");
                r.put("durationMinutes",0).put("status","completed");
            }else if(type.equals("work")){
                long start=parseLocal(r.optString("workStart")),end=r.optString("workEnd").isEmpty()?System.currentTimeMillis():parseLocal(r.optString("workEnd"));boolean ongoing=r.optString("workEnd").isEmpty();
                if(!r.optString("workStart").startsWith(date+"T")||end<=start||(!ongoing&&end-start>7*86400000L))throw new Exception("工作时间格式无效，班次日期须等于上班日期");
                if(!r.has("breaks"))r.put("breaks",new JSONArray());JSONArray breaks=r.getJSONArray("breaks");java.util.ArrayList<JSONObject> intervals=new java.util.ArrayList<>();for(int i=0;i<breaks.length();i++)intervals.add(breaks.getJSONObject(i));java.util.Collections.sort(intervals,(a,b)->a.optString("start").compareTo(b.optString("start")));long previous=start;
                for(int i=0;i<intervals.size();i++){JSONObject b=intervals.get(i);long bs=parseLocal(b.optString("start")),be=b.optString("end").isEmpty()?end:parseLocal(b.optString("end"));if(bs<start||bs<previous||be<bs||be>end||(b.optString("end").isEmpty()&&(!ongoing||i!=intervals.size()-1)))throw new Exception("休息段必须在班次内，且不能重叠");previous=be;}
                try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM records WHERE type='work' AND id<>?",new String[]{id})){while(c.moveToNext()){JSONObject other=new JSONObject(c.getString(0));if(other.optBoolean("attendance"))continue;long os=parseLocal(other.optString("workStart")),oe=other.optString("workEnd").isEmpty()?Long.MAX_VALUE:parseLocal(other.optString("workEnd"));long newEnd=ongoing?Long.MAX_VALUE:end;if(start<oe&&newEnd>os)throw new Exception("工作班次不能重叠，请调整时间");}}
            }
            JSONObject previous=record(id);if(!r.has("createdAt"))r.put("createdAt",System.currentTimeMillis());r.put("updatedAt",Math.max(System.currentTimeMillis(),previous==null?0:previous.optLong("updatedAt")+1));
            android.content.ContentValues values=new android.content.ContentValues();values.put("id",id);values.put("type",type);values.put("date",date);values.put("title",title);values.put("platform",r.optString("platform"));values.put("payload",r.toString());
            if(getWritableDatabase().insertWithOnConflict("records",null,values,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new Exception("记录写入失败");invalidateWikiJobs(db,id);db.delete("wiki_classification_jobs","id=?",new String[]{id});LifeCaptureStore.index(db,r);LifeMemoryExtraction.onRecordSaved(db,r,previous!=null);if(!type.equals("creation")&&!type.equals("xinyi"))WikiAutomation.enqueue(getWritableDatabase(),id,r.getLong("updatedAt"),"upsert");else db.delete("wiki_queue","id=?",new String[]{id});WikiClassificationService.schedule(MainActivity.this);WorkLogMigration.split(db,r);return r;
        }
        private JSONObject record(String id)throws Exception{try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM records WHERE id=?",new String[]{id})){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}}
        private void invalidateWikiJobs(SQLiteDatabase db,String source)throws Exception{java.util.ArrayList<String> ids=new java.util.ArrayList<>();try(Cursor c=db.rawQuery("SELECT id,payload FROM wiki_jobs",null)){while(c.moveToNext()){JSONObject versions=new JSONObject(c.getString(1)).optJSONObject("versions");if(versions!=null&&versions.has(source))ids.add(c.getString(0));}}for(String id:ids)db.delete("wiki_jobs","id=?",new String[]{id});}
        synchronized Object wikiJob(String id)throws Exception{try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM wiki_jobs WHERE id=?",new String[]{id})){return c.moveToFirst()?new JSONObject(c.getString(0)):JSONObject.NULL;}}
        synchronized JSONObject saveWikiJob(JSONObject job)throws Exception{SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{String id=job.getString("id");if(id.length()>200||!id.matches("(compile-|classify-).+"))throw new Exception("Wiki进度编号无效");JSONObject versions=job.getJSONObject("versions");java.util.Iterator<String> keys=versions.keys();while(keys.hasNext()){String key=keys.next();JSONObject r=record(key);if(r==null||r.optLong("updatedAt")!=versions.getLong(key))throw new Exception("Wiki来源已变化，将重新整理，旧进度未覆盖");}android.content.ContentValues v=new android.content.ContentValues();v.put("id",id);v.put("payload",job.toString());if(db.insertWithOnConflict("wiki_jobs",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new Exception("Wiki进度保存失败");db.setTransactionSuccessful();return job;}finally{db.endTransaction();}}
        synchronized boolean deleteWikiJob(String id){getWritableDatabase().delete("wiki_jobs","id=?",new String[]{id});return true;}
        synchronized JSONObject wikiQueue()throws Exception{return WikiAutomation.queue(getReadableDatabase(),MainActivity.this);}
        synchronized int ackWikiQueue(JSONArray jobs)throws Exception{return WikiAutomation.acknowledge(getWritableDatabase(),jobs);}
        synchronized JSONArray assignTopics(JSONArray items)throws Exception{return WikiAutomation.assign(getWritableDatabase(),items);}
        synchronized int backfillWiki()throws Exception{return WikiAutomation.backfill(getWritableDatabase());}
        synchronized boolean deleteRecord(String id)throws Exception{SQLiteDatabase db=getWritableDatabase();boolean own=!db.inTransaction();if(own)db.beginTransaction();try{JSONObject before=record(id);if(before!=null){StudyAssessmentStore.delete(db,id);ReaderChatStore.delete(db,id);db.delete("records","id=?",new String[]{id});db.delete("quant_label_jobs","id=?",new String[]{id});InformationUnits.delete(db,id);LifeMemoryStore.deleteForRecord(db,id);db.delete("life_capture_records","record_id=?",new String[]{id});invalidateWikiJobs(db,id);if(!before.optString("type").equals("creation")&&!before.optString("type").equals("xinyi"))WikiAutomation.enqueue(db,id,Math.max(System.currentTimeMillis(),before.optLong("updatedAt")+1),"delete");else db.delete("wiki_queue","id=?",new String[]{id});}if(own)db.setTransactionSuccessful();WikiBackgroundService.schedule(MainActivity.this);return true;}finally{if(own)db.endTransaction();}}
        synchronized Object applyAction(JSONObject action)throws Exception{SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{String id=action.getString("recordId"),kind=action.getString("kind"),source=action.optString("sourceMessageId");JSONObject current=record(id);if(current==null||current.optLong("updatedAt")!=action.getLong("expectedVersion"))throw new Exception("记录已被修改或删除，请重新检索并确认，未覆盖新数据");JSONObject before=source.isEmpty()?null:new JSONObject(current.toString());JSONArray sources=source.isEmpty()?null:ChatEdits.recordSources(db,id);Object result;if(kind.equals("delete"))result=deleteRecord(id);else if(kind.equals("update")){JSONObject incoming=action.optJSONObject("patch");if(incoming==null){incoming=action.getJSONObject("record");if(!id.equals(incoming.getString("id"))||!current.getString("type").equals(incoming.getString("type")))throw new Exception("更新不能更换记录编号或类型");}JSONArray clear=action.optJSONArray("clearFields");for(String k:new String[]{"title","date","platform","contentType","tags","note","url","durationMinutes","occurredAt","workStart","workEnd","breaks"})if(incoming.has(k)){boolean explicit=false;if(clear!=null)for(int i=0;i<clear.length();i++)if(k.equals(clear.optString(i)))explicit=true;if(k.equals("note")&&!current.optString(k).isEmpty()&&(incoming.isNull(k)||incoming.optString(k).isEmpty())&&!explicit)continue;current.put(k,incoming.get(k));}result=save(current,false);}else throw new Exception("不允许的记录操作");ChatEdits.remember(db,source,before,result instanceof JSONObject?(JSONObject)result:null,sources);db.setTransactionSuccessful();return result;}finally{db.endTransaction();}}
        synchronized void saveMessage(JSONObject m)throws Exception{ChatStore.message(getWritableDatabase(),MainActivity.this,m);}
        synchronized JSONObject replaceChatMessage(JSONObject request)throws Exception{
            return ChatEdits.replace(getWritableDatabase(),MainActivity.this,request,new ChatEdits.Records(){
                @Override public void restore(JSONObject record)throws Exception{save(record,true);}
                @Override public void delete(String id)throws Exception{deleteRecord(id);}
            });
        }
    }
    private static String norm(String x){return java.text.Normalizer.normalize(x,java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{P}\\p{S}]", "");}
    private static long parseLocal(String x)throws Exception{if(!x.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}"))throw new Exception("时间格式无效");SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",Locale.US);f.setLenient(false);ParsePosition p=new ParsePosition(0);Date d=f.parse(x,p);if(d==null||p.getIndex()!=x.length())throw new Exception("时间格式无效");return d.getTime();}
    private SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias("quantlife-secrets")){KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");gen.init(new KeyGenParameterSpec.Builder("quantlife-secrets",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());gen.generateKey();}
        return (SecretKey)ks.getKey("quantlife-secrets",null);
    }
    private JSONObject privateSettings() throws Exception {
        SharedPreferences sp=getSharedPreferences("secure",MODE_PRIVATE);String encrypted=sp.getString("settings",null);if(encrypted==null)return new JSONObject();
        String[] parts=encrypted.split(":");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));return new JSONObject(new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));
    }
    private void encryptSettings(JSONObject s)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());String encrypted=Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(s.toString().getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);if(!getSharedPreferences("secure",MODE_PRIVATE).edit().putString("settings",encrypted).commit())throw new Exception("设置保存失败");WikiClassificationService.schedule(this);}
    private JSONObject wikiPipeline(JSONObject p)throws Exception{
        SQLiteDatabase db=store.getReadableDatabase();JSONObject out=WikiBackgroundStore.status(db,p),settings=privateSettings(),embedding=WikiEmbedding.status(db,settings);
        JSONObject profiles=settings.optJSONObject("profiles"),profile=profiles==null?null:profiles.optJSONObject(settings.optString("activeProfile"));boolean modelConfigured=profile!=null&&!profile.optString("apiKey").trim().isEmpty();
        JSONObject progress=WikiPipelineProgress.snapshot(db,out,embedding,WikiWorkPolicy.paused(this),WikiWorkPolicy.reason(this),getSharedPreferences("wiki-pipeline",0).getString("message",""),modelConfigured);
        return out.put("embedding",embedding).put("paused",WikiWorkPolicy.paused(this)).put("wikiRevision",WikiReadStore.revision(db)).put("progress",progress).put("message",progress.getString("message"));
    }
    private JSONObject publicSettings()throws Exception{JSONObject s=privateSettings();JSONObject vectorConfig=WikiEmbedding.publicConfig(s);s.put("imageGeneration",ImageGeneration.publicConfig(s.optJSONObject("imageGeneration")));s.put("wikiAutomation",WikiAutomation.settings(this));s.put("wikiEmbedding",vectorConfig);s.put("amap",new JSONObject().put("keyConfigured",!s.optString("amapWebKey").isEmpty()));s.remove("mapTileKey");s.remove("amapWebKey");JSONObject search=DeepSeekTools.settings(s);search.put("keyConfigured",!search.optString("apiKey").isEmpty());search.remove("apiKey");s.put("linkSearch",search);JSONObject profiles=s.optJSONObject("profiles");if(profiles!=null){java.util.Iterator<String> it=profiles.keys();while(it.hasNext()){JSONObject p=profiles.getJSONObject(it.next());p.put("keyConfigured",!p.optString("apiKey").isEmpty());p.remove("apiKey");}}return s;}

    private JSONObject ask(JSONObject p)throws Exception{return ModelRequests.ask(this,p);}
    private static byte[] readBytes(InputStream input,int max)throws Exception{try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>max)throw new Exception("文件超过大小限制");out.write(buffer,0,n);}return out.toByteArray();}}
    private JSONObject adoptPublication(JSONObject imported)throws Exception{
        String id="knowflow-"+imported.getString("id");
        JSONObject existing=store.record(id);if(existing!=null)return new JSONObject(existing.toString()).put("alreadyImported",true);
        JSONObject record=PublicationArticle.record(this,publications,imported,id);
        return store.saveDocument(record,true,null);
    }
    private void migratePublicationRecords()throws Exception{
        android.content.SharedPreferences prefs=getSharedPreferences("publication-record-migrations",MODE_PRIVATE);
        JSONArray rows=publications.list();for(int i=0;i<rows.length();i++){String id=rows.getJSONObject(i).getString("id");if(prefs.getBoolean(id,false))continue;try{adoptPublication(publications.get(id));prefs.edit().putBoolean(id,true).commit();}catch(Exception error){event("notice",new JSONObject().put("message","旧资料转入学习记录失败："+cleanError(error)));}}
    }
    private void handleShare(Intent intent) {
        if(!Intent.ACTION_SEND.equals(intent.getAction()))return;
        Uri uri=intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if(uri!=null)readAttachment(uri,"attachment");else{String text=intent.getStringExtra(Intent.EXTRA_TEXT);if(text!=null){try{JSONObject data=new JSONObject();data.put("kind","text");data.put("name","分享内容");data.put("text",text);event("attachment",data);}catch(Exception ignored){}}}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
        if(request==EXPORT_WIKI_DIAGNOSTIC){
            Uri destination=data==null?null:data.getData();
            if(result!=RESULT_OK||destination==null){try{event("wikiDiagnosticExport",WikiDiagnosticExportManager.cancel(this));}catch(Exception ignored){}return;}
            wikiExportTasks.execute(()->{try{event("wikiDiagnosticExport",WikiDiagnosticExportManager.save(this,destination));}catch(Exception error){try{event("notice",new JSONObject().put("message","知识诊断导出失败，请重试"));}catch(Exception ignored){}}});return;
        }
        if(request==EXPORT_ANALYSIS){
            Uri destination=data==null?null:data.getData();
            if(result!=RESULT_OK||destination==null){try{event("analysisExport",AnalysisExportManager.cancel(this));}catch(Exception ignored){}return;}
            tasks.execute(()->{try{event("analysisExport",AnalysisExportManager.save(this,destination));}catch(Exception error){try{event("notice",new JSONObject().put("message","分析导出失败，请重试"));}catch(Exception ignored){}}});return;
        }
        if(request==20){if(result==RESULT_OK)try{event("articleReady",new JSONObject());}catch(Exception ignored){}return;}
        if(request==16){if(result==RESULT_OK)tasks.execute(()->{try{JSONObject s=FeishuImport.pending(this);if(s!=null)event("feishuReady",store.feishuPreview(s));}catch(Exception ex){try{event("notice",new JSONObject().put("message",cleanError(ex)));}catch(Exception ignored){}}});return;}
        if(request==EXPORT_CAPTURE_FILE){
            String id=captureExportId;captureExportId="";
            Uri destination=data==null?null:data.getData();
            if(result!=RESULT_OK||destination==null||id.isEmpty())return;
            tasks.execute(()->{
                try(java.io.InputStream in=new java.io.FileInputStream(LifeCaptureStore.file(this,id));
                    java.io.OutputStream out=getContentResolver().openOutputStream(destination)){
                    if(out==null)throw new Exception("无法写入所选位置");
                    byte[] buffer=new byte[16384];for(int n;(n=in.read(buffer))!=-1;)out.write(buffer,0,n);
                    event("notice",new JSONObject().put("message","原附件已保存"));
                }catch(Exception error){try{event("notice",new JSONObject().put("message",cleanError(error)));}catch(Exception ignored){}}
            });
            return;
        }
        if(request==EXPORT_IMAGE){String imageId=imageExportId;imageExportId="";Uri destination=data==null?null:data.getData();
            if(result!=RESULT_OK||destination==null){try{event("notice",new JSONObject().put("message","已取消图片保存"));}catch(Exception ignored){}return;}
            tasks.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(destination,"wt")){RecordImageExport.write(this,imageId,out);event("notice",new JSONObject().put("message","图片已保存到所选位置"));}catch(Exception ex){try{event("notice",new JSONObject().put("message","图片保存失败："+cleanError(ex)));}catch(Exception ignored){}}});return;
        }
        if(request==EXPORT_TRACK_FEEDBACK){Uri destination=data==null?null:data.getData();if(result!=RESULT_OK||destination==null){feedbackBusy.set(false);feedbackEvent("cancelled",0,0,"已取消导出");return;}if(!feedbackRunning.compareAndSet(false,true))return;feedbackBusy.set(true);
            feedbackEvent("writing",0,0,"正在导出全部定位…");tasks.execute(()->{try{
                JSONObject report;try(TrackStore feedbackStore=new TrackStore(getApplicationContext());OutputStream out=getContentResolver().openOutputStream(destination,"wt")){
                    if(out==null)throw new java.io.IOException("无法写入所选位置");report=TrackFeedback.write(this,feedbackStore,out,(done,total)->feedbackEvent("writing",done,total,"正在导出 "+done+" / "+total+" 个定位点…"));
                }
                feedbackRunning.set(false);feedbackBusy.set(false);feedbackEvent("complete",report.getLong("totalRawPoints"),report.getLong("totalRawPoints"),"已保存全部定位："+report.getInt("dateCount")+" 个日期，"+report.getLong("totalRawPoints")+" 个点。请自行分享给信任的人。");
            }catch(Exception e){feedbackRunning.set(false);feedbackBusy.set(false);feedbackEvent("failed",0,0,"导出失败："+cleanError(e)+"；生成的文件可能不完整，请重试。");}finally{feedbackRunning.set(false);feedbackBusy.set(false);}});return;
        }
        if(result!=RESULT_OK||data==null){
            if(request==PICK)try{
                if(pickKind.equals("record-image"))event("recordImageCancelled",new JSONObject().put("recordId",pickRecordId));
                else if(pickKind.equals("attachment"))event("attachments",new JSONObject().put("items",new JSONArray()));
            }catch(Exception ignored){}
            return;
        }
        final Uri uri=data.getData()!=null?data.getData():request==PICK&&data.getClipData()!=null&&data.getClipData().getItemCount()>0?data.getClipData().getItemAt(0).getUri():null;
        if(uri==null){
            if(request==PICK)try{
                if(pickKind.equals("record-image"))event("recordImageCancelled",new JSONObject().put("recordId",pickRecordId));
                else if(pickKind.equals("attachment"))event("attachments",new JSONObject().put("items",new JSONArray())
                    .put("errors",new JSONArray().put("没有选到可读取的附件")));
                else event("notice",new JSONObject().put("message","没有选到可读取的备份"));
            }catch(Exception ignored){}
            return;
        }
        if(request==PICK) {
            if(pickKind.equals("attachment")&&data.getClipData()!=null) {
                java.util.LinkedHashSet<Uri> selected=new java.util.LinkedHashSet<>();
                android.content.ClipData clip=data.getClipData();
                for(int i=0;i<clip.getItemCount();i++) {
                    Uri item=clip.getItemAt(i).getUri();
                    if(item!=null)selected.add(item);
                }
                readChatAttachments(new java.util.ArrayList<>(selected));
            } else readAttachment(uri,pickKind);
        }
        if(request==PICK_ROADS){try{event("notice",new JSONObject().put("message","正在本机导入路网，完成前请保持App打开"));}catch(Exception ignored){}roadTasks.execute(()->{try{RoadNetwork.importFile(this,uri);event("offlineMap",new JSONObject().put("message","离线路网已导入；道路推断不改写原定位或里程"));}catch(Exception e){try{event("notice",new JSONObject().put("message","路网导入失败："+cleanError(e)));}catch(Exception ignored){}}});}
        if(request==PICK_MAP){tasks.execute(()->{try{OfflineMap.importFile(this,uri);event("offlineMap",new JSONObject().put("message","离线地图已导入，不影响轨迹记录"));}catch(Exception e){try{event("notice",new JSONObject().put("message","地图导入失败："+cleanError(e)));}catch(Exception ignored){}}});}
        if(request==EXPORT){tasks.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){out.write(exportBytes);JSONObject o=new JSONObject();o.put("message",exportLabel);event("notice",o);}catch(Exception e){try{JSONObject o=new JSONObject();o.put("message","导出失败："+cleanError(e));event("notice",o);}catch(Exception ignored){}}});}
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putBoolean("pendingTrackStart",pendingTrackStart);out.putBoolean("pendingTrackAutomatic",pendingTrackAutomatic);out.putString("pickKind",pickKind);out.putString("pickRecordId",pickRecordId);out.putString("imageExportId",imageExportId);out.putString("captureExportId",captureExportId);super.onSaveInstanceState(out);}
    private String attachmentName(Uri uri) {
        String name=uri.getLastPathSegment()==null?"附件":uri.getLastPathSegment();
        try(Cursor cursor=getContentResolver().query(uri,null,null,null,null)) {
            if(cursor!=null&&cursor.moveToFirst()) {
                int index=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if(index>=0&&cursor.getString(index)!=null)name=cursor.getString(index);
            }
        }
        return name;
    }

    private void readAttachment(Uri uri,String kind){
        if (kind.equals("attachment")) {
            readChatAttachments(java.util.Collections.singletonList(uri));
            return;
        }
        String recordId=pickRecordId;
        tasks.execute(()->{
            try {
                String name=attachmentName(uri);
                if(kind.equals("record-image")){
                    JSONObject image=RecordMedia.importImage(this,uri,name).put("recordId",recordId)
                        .put("deliveryId",java.util.UUID.randomUUID().toString());
                    if(!getSharedPreferences("record-image-delivery",MODE_PRIVATE).edit().putString("pending",image.toString()).commit())
                        throw new java.io.IOException("图片回传暂存失败，请重新选择");
                    event("recordImage",image);
                    return;
                }
                if(!kind.equals("backup"))throw new Exception("附件选择类型无效");
                byte[] bytes=readBytes(getContentResolver().openInputStream(uri),192*1024*1024);
                JSONObject backup=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
                if(!"quantlife".equals(backup.optString("format"))||backup.optInt("version")!=1)
                    throw new Exception("这不是知时的数据备份");
                event("backup",backup);
            } catch(Exception error) {
                try{
                    if(kind.equals("record-image"))event("recordImageCancelled",new JSONObject().put("recordId",recordId));
                    event("notice",new JSONObject().put("message",cleanError(error)));
                }catch(Exception ignored){}
            }
        });
    }

    private void readChatAttachments(java.util.List<Uri> selected) {
        tasks.execute(()->{
            JSONArray items=new JSONArray(),errors=new JSONArray();
            try {
                if(selected.size()>10) {
                    errors.put("每次最多选择 10 个附件，请分批添加");
                } else {
                    int imageCharacters=0;
                    for(Uri uri:selected) {
                        String name="附件";
                        try {
                            name=attachmentName(uri);
                            JSONObject item=readChatAttachment(uri,name);
                            int length=item.optString("data").length();
                            if(imageCharacters+length>16*1024*1024)throw new Exception("本次选择的图片合计过大");
                            imageCharacters+=length;
                            items.put(item);
                        } catch(Exception failed) {
                            errors.put(name+" · "+cleanError(failed));
                        }
                    }
                }
                event("attachments",new JSONObject().put("items",items).put("errors",errors));
            } catch(Exception ignored) {}
        });
    }

    private JSONObject readChatAttachment(Uri uri,String name) throws Exception {
        String mime=getContentResolver().getType(uri),lower=name.toLowerCase(Locale.ROOT);
        if(mime==null)mime="application/octet-stream";
        byte[] bytes=readBytes(getContentResolver().openInputStream(uri),FILE_LIMIT);
        if(ChatAttachmentFiles.supports(name))return ChatAttachmentFiles.stage(this,name,bytes);
        if(lower.endsWith(".pdf")||mime.equals("application/pdf")) {
            return ChatAttachmentFiles.stage(this,name+".pdf",bytes);
        }
        JSONObject out=new JSONObject().put("name",name).put("size",bytes.length);
        if(mime.startsWith("image/")||lower.matches(".*\\.(png|jpe?g|webp|gif|heic|heif)$")){
            BitmapFactory.Options bounds=new BitmapFactory.Options();
            bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
            BitmapFactory.Options opts=new BitmapFactory.Options();
            int sample=1;
            while(Math.max(bounds.outWidth,bounds.outHeight)/sample>1600)sample*=2;
            opts.inSampleSize=sample;
            Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            if(bitmap==null)throw new Exception("无法读取这张图片");
            ByteArrayOutputStream image=new ByteArrayOutputStream();
            try{bitmap.compress(Bitmap.CompressFormat.JPEG,86,image);}finally{bitmap.recycle();}
            return out.put("kind","image").put("data","data:image/jpeg;base64,"+Base64.encodeToString(image.toByteArray(),Base64.NO_WRAP));
        }
        if(mime.startsWith("text/")||lower.matches(".*\\.(txt|md|csv|json|log)$")){
            String text=new String(bytes,StandardCharsets.UTF_8);
            if(text.length()>30000)throw new Exception("单个文本附件最多 30000 字，请截取相关部分");
            return out.put("kind","text").put("text",text);
        }
        throw new Exception("支持图片、PDF、Word、PPT、Excel、TXT、Markdown、CSV 和 JSON");
    }

    private static String readDocx(byte[] bytes) throws Exception {
        try(ZipInputStream zip=new ZipInputStream(new java.io.ByteArrayInputStream(bytes))){
            for(ZipEntry entry;(entry=zip.getNextEntry())!=null;){
                if(!entry.getName().equals("word/document.xml"))continue;
                String xml=new String(readBytes(zip,3*1024*1024),StandardCharsets.UTF_8);
                if(xml.contains("<!DOCTYPE")||xml.contains("<!ENTITY"))throw new Exception("不支持包含外部实体的文档");
                XmlPullParser parser=Xml.newPullParser();
                parser.setInput(new java.io.StringReader(xml));
                StringBuilder text=new StringBuilder();
                boolean inText=false;
                for(int event=parser.getEventType();event!=XmlPullParser.END_DOCUMENT;event=parser.next()){
                    if(event==XmlPullParser.START_TAG&&("t".equals(parser.getName())||"w:t".equals(parser.getName())))inText=true;
                    else if(event==XmlPullParser.TEXT&&inText)text.append(parser.getText());
                    else if(event==XmlPullParser.END_TAG){
                        String tag=parser.getName();
                        if("t".equals(tag)||"w:t".equals(tag))inText=false;
                        if("p".equals(tag)||"w:p".equals(tag))text.append('\n');
                    }
                    if(text.length()>30000)throw new Exception("Word 文本超过 30000 字，请使用 DeepSeek 官方解析");
                }
                if(text.toString().trim().isEmpty())break;
                return text.toString();
            }
        }
        throw new Exception("Word 文档没有可提取的文本，请使用 DeepSeek 官方解析");
    }
}
