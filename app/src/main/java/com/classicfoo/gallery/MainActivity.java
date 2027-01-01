package com.classicfoo.gallery;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.provider.MediaStore;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import com.classicfoo.gallery.GalleryLogic.Photo;

public final class MainActivity extends Activity {
    static final int WHITE=0xffffffff, INK=0xff171717, MUTED=0xff777777, LINE=0xffe5e5e5, GREY=0xffededed, DARK=0xff101010;
    static final int PERMISSION=101, TRASH=102, LEGACY_PERMISSION=103, LEGACY_DELETE=104, ONE_TAP_PERMISSION=105;
    final ArrayDeque<Photo> legacyQueue=new ArrayDeque<>();
    LocalTrash.Entry legacyPending;boolean legacyBusy;int legacyMoved;
    final Set<String> legacyRemoved=new HashSet<>(), systemPending=new HashSet<>(), optimisticTrash=new LinkedHashSet<>();boolean systemDeleting;int trashMutationGeneration;
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final ThreadPoolExecutor viewerIO=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>(2),new ThreadPoolExecutor.DiscardOldestPolicy());
    final ThreadPoolExecutor prefetchIO=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>(2),new ThreadPoolExecutor.DiscardOldestPolicy());
    final ThreadPoolExecutor thumbs=new ThreadPoolExecutor(3,3,0L,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>(96),new ThreadPoolExecutor.DiscardOldestPolicy());
    final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(24*1024*1024){@Override protected int sizeOf(String k,Bitmap b){return b.getByteCount();}};
    // Distinct byte-bounded caches: grid tiles, fitted previews, and sharper viewer frames.
    final LruCache<String,Bitmap> previews=new LruCache<String,Bitmap>(6*1024*1024){@Override protected int sizeOf(String k,Bitmap b){return b.getByteCount();}};
    final LruCache<String,Bitmap> fullFrames=new LruCache<String,Bitmap>(24*1024*1024){@Override protected int sizeOf(String k,Bitmap b){return b.getByteCount();}};
    List<Photo> photos=new ArrayList<>(), deleted=new ArrayList<>(), shown=new ArrayList<>(), viewSet=new ArrayList<>();
    final Set<String> favourites=new HashSet<>(), selected=new LinkedHashSet<>();
    String tab="photos", album="", albumName="", query="";
    boolean trashMode,searching,selecting,dense,loading,loaded,resumed,observing,destroyed,requesting,refreshAgain;
    int accessGeneration=0, lastAccess=-1, anchorPos=0,anchorTop=0;
    volatile int viewerGeneration=0;
    String currentUri=null;
    int currentIndex=0;
    LinearLayout root,body,header,footer;
    FrameLayout viewerStage; LinearLayout viewerInfo,viewerTools; ImageButton viewerDetails;
    int gridMotionGeneration; TextView title,empty; ListView list; Rows adapter; EditText search;
    String loadError="";
    final ContentObserver observer=new ContentObserver(main){@Override public void onChange(boolean self){if(resumed){main.removeCallbacks(refreshTask);main.postDelayed(refreshTask,300);}}};
    final Runnable refreshTask=()->refresh();
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    int access(){
        if(Build.VERSION.SDK_INT>=33){if(checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)==PackageManager.PERMISSION_GRANTED)return 2;
            if(Build.VERSION.SDK_INT>=34&&checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)==PackageManager.PERMISSION_GRANTED)return 1;
            return 0;}
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED?2:0;
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);try{TrashExpiryJob.schedule(this);}catch(RuntimeException ignored){}getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        favourites.addAll(getPreferences(MODE_PRIVATE).getStringSet("favourites",Collections.emptySet()));
        dense=getPreferences(MODE_PRIVATE).getBoolean("dense",false);
        lastAccess=access(); if(lastAccess==0)permissionPage();else gallery(false);
    }
    @Override protected void onResume(){super.onResume();resumed=true;int a=access();if(a!=lastAccess){clearVisible();lastAccess=a;if(a>0)gallery(false);}
        if(a==0){if(observing){getContentResolver().unregisterContentObserver(observer);observing=false;}if(!requesting)permissionPage();return;}if(!observing){try{getContentResolver().registerContentObserver(MediaLibrary.IMAGES,true,observer);observing=true;}catch(RuntimeException ignored){}}
        if(root==null||list==null&&currentUri==null)gallery(false);refresh();
    }
    @Override protected void onPause(){resumed=false;main.removeCallbacks(refreshTask);if(observing){getContentResolver().unregisterContentObserver(observer);observing=false;}super.onPause();}
    @Override protected void onDestroy(){destroyed=true;main.removeCallbacksAndMessages(null);io.shutdownNow();thumbs.shutdownNow();viewerIO.shutdownNow();prefetchIO.shutdownNow();clearImageCaches();super.onDestroy();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(currentUri!=null){viewerStage=null;showViewer();}else if(access()>0){captureAnchor();gallery(true);}else permissionPage();}
    void clearVisible(){accessGeneration++;photos=new ArrayList<>();deleted=new ArrayList<>();viewSet.clear();shown.clear();currentUri=null;viewerGeneration++;cancelViewerQueue();clearImageCaches();loaded=false;selected.clear();selecting=false;resetAnchor();}
    void askPermission(){requesting=true;if(Build.VERSION.SDK_INT>=34)requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED},PERMISSION);else if(Build.VERSION.SDK_INT>=33)requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES},PERMISSION);else requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},PERMISSION);}
    @Override public void onRequestPermissionsResult(int rc,String[] p,int[] g){super.onRequestPermissionsResult(rc,p,g);if(rc==ONE_TAP_PERMISSION){showOneTapStatus();return;}if(rc==LEGACY_PERMISSION){if(checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)==PackageManager.PERMISSION_GRANTED){legacyNext();}else{legacyFinish("Permission was declined. The original photos have not been deleted.");}return;}if(rc==PERMISSION){requesting=false;clearVisible();lastAccess=access();if(lastAccess>0){gallery(false);refresh();}else permissionPage();}}
    void refresh(){
        if(destroyed||access()==0||requesting)return;
        if(legacyBusy&&!optimisticTrash.isEmpty()){refreshAgain=true;return;}
        if(loading){refreshAgain=true;return;}
        loading=true;int startedAccess=access(), startedGeneration=accessGeneration,startedTrashMutation=trashMutationGeneration;loadError="";
        if(adapter!=null&&!loaded)updateRows(false);
        io.execute(()->{List<Photo> a=null,t=null;String err="";try{a=MediaLibrary.read(getContentResolver(),false);LocalTrash.expire(this);t=new ArrayList<>(MediaLibrary.read(getContentResolver(),true));t.addAll(LocalTrash.list(this));t=GalleryLogic.sorted(t);}catch(Exception e){err="Couldn't read the photo library. Check photo access and try again.";}
            final List<Photo> ap=a,tp=t;final String error=err;
            main.post(()->{if(destroyed)return;loading=false;if(startedAccess!=access()||startedGeneration!=accessGeneration||startedTrashMutation!=trashMutationGeneration||requesting){if(access()>0&&resumed)refresh();return;}
                if(ap!=null){photos=ap;deleted=tp!=null?tp:new ArrayList<>();loaded=true;}
                loadError=error;
                if(currentUri!=null){List<Photo> source=trashMode?deleted:photos;boolean exists=false;for(Photo p:source)if(p.uri.equals(currentUri)){exists=true;break;}
                    if(!exists&&ap!=null&&!legacyBusy&&!systemPending.contains(currentUri)){closeViewer();toast("Photo is no longer available");}
                }else if(adapter!=null){captureAnchor();updateRows(true);}
                if(refreshAgain){refreshAgain=false;if(resumed)refresh();}
            });
        });
    }
    TextView text(String s,int sp,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(sp);v.setTextColor(color);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    GradientDrawable rounded(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    void line(LinearLayout l,int color){View v=new View(this);v.setBackgroundColor(color);l.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    void pad(LinearLayout l,int x,int y){l.setPadding(dp(x),dp(y),dp(x),dp(y));}
    void addWeighted(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    ImageButton icon(int res,String label,int color,Runnable action){ImageButton b=new ImageButton(this);b.setImageResource(res);b.setImageTintList(ColorStateList.valueOf(color));b.setBackgroundColor(Color.TRANSPARENT);GalleryMotion.ripple(b,color==WHITE);b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);b.setContentDescription(label);b.setOnClickListener(v->action.run());return b;}
    void addIcon(LinearLayout l,ImageButton b){l.addView(b,new LinearLayout.LayoutParams(dp(44),dp(44)));}
    TextView action(String s,int color,Runnable run){TextView v=text(s,14,color,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(10),dp(12),dp(10),dp(12));GalleryMotion.ripple(v,color==WHITE);v.setOnClickListener(w->run.run());return v;}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void message(String s){new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show();}
    void base(boolean dark){
        viewerStage=null;viewerInfo=null;viewerTools=null;viewerDetails=null;gridMotionGeneration++;
        root=col();root.setBackgroundColor(dark?DARK:WHITE);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});
        getWindow().setStatusBarColor(dark?DARK:WHITE);getWindow().setNavigationBarColor(dark?DARK:WHITE);
        if(Build.VERSION.SDK_INT>=30&&getWindow().getInsetsController()!=null)getWindow().getInsetsController().setSystemBarsAppearance(dark?0:WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        setContentView(root);root.requestApplyInsets();
    }
    void permissionPage(){list=null;adapter=null;currentUri=null;base(false);LinearLayout p=col();p.setPadding(dp(24),dp(32),dp(24),dp(16));root.addView(p);p.addView(text("Gallery",34,INK,true));p.addView(text("Your photos. On your phone.",17,MUTED,false));TextView detail=text("Allow photo access to browse your device’s images. Nothing is uploaded. You can choose full access or selected photos on supported Android versions.",16,INK,false);detail.setPadding(0,dp(24),0,dp(20));p.addView(detail);TextView grant=action("Allow photo access",WHITE,this::askPermission);grant.setBackground(rounded(INK,24));p.addView(grant,new LinearLayout.LayoutParams(-1,dp(52)));p.addView(action("Open app settings",INK,()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())))));}
    void resetAnchor(){anchorPos=0;anchorTop=0;}
    void captureAnchor(){if(list!=null&&list.getChildCount()>0){anchorPos=list.getFirstVisiblePosition();anchorTop=list.getChildAt(0).getTop();}}
    void hideKeyboard(){if(getCurrentFocus()!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getCurrentFocus().getWindowToken(),0);}
    void gallery(boolean keep){
        currentUri=null;viewerGeneration++;cancelViewerQueue();base(false);header=row();header.setPadding(dp(13),dp(8),dp(8),dp(4));root.addView(header,new LinearLayout.LayoutParams(-1,dp(62)));
        drawHeader();
        search=null;
        if(searching&&!selecting){search=new EditText(this);search.setSingleLine();search.setTextColor(INK);search.setTextSize(15);search.setHint("Search filenames, dates or albums");search.setText(query);search.setSelectAllOnFocus(false);search.setBackground(rounded(GREY,18));search.setPadding(dp(15),0,dp(12),0);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(45));sp.setMargins(dp(14),dp(3),dp(14),dp(8));root.addView(search,sp);search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){query=s.toString();resetAnchor();updateRows(false);}public void afterTextChanged(Editable e){}});}
        if(trashMode&&Build.VERSION.SDK_INT<30){TextView binNote=text("Photos expire after 10 days. Recovery copies stay on this phone.",12,MUTED,false);binNote.setPadding(dp(16),dp(3),dp(16),dp(6));root.addView(binNote);}
        if(access()==1){TextView partial=action("Selected photos only · Manage access",INK,this::askPermission);partial.setBackgroundColor(GREY);root.addView(partial);}
        FrameLayout holder=new FrameLayout(this);root.addView(holder,new LinearLayout.LayoutParams(-1,0,1));
        list=new PhotoGridList();list.setDivider(null);list.setDividerHeight(0);list.setSelector(android.R.color.transparent);list.setClipToPadding(false);list.setPadding(0,0,0,dp(8));list.setVerticalScrollBarEnabled(false);holder.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=text("",15,MUTED,false);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(24),dp(20),dp(24),dp(20));holder.addView(empty,new FrameLayout.LayoutParams(-1,-1));empty.setVisibility(View.GONE);
        adapter=new Rows();list.setAdapter(adapter);
        line(root,LINE);footer=row();footer.setGravity(Gravity.CENTER);footer.setPadding(dp(8),dp(7),dp(8),dp(8));root.addView(footer,new LinearLayout.LayoutParams(-1,dp(66)));drawFooter();updateRows(keep);
    }
    void drawHeader(){header.removeAllViews();
        if(!album.isEmpty()||selecting)addIcon(header,icon(selecting?R.drawable.ic_x:R.drawable.ic_back,"Back",INK,this::back));
        title=text(titleText(),29,INK,true);title.setSingleLine(true);title.setEllipsize(TextUtils.TruncateAt.END);addWeighted(header,title);
        if(selecting){header.addView(action("Select all",INK,()->{if(shown.size()==selected.size())selected.clear();else for(Photo p:shown)selected.add(p.uri);updateSelection();}));}
        else {addIcon(header,icon(R.drawable.ic_search,"Search photos",INK,()->{searching=!searching;if(!searching)query="";captureAnchor();gallery(true);if(searching){search.requestFocus();main.postDelayed(()->{if(search!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);},100);}}));addIcon(header,icon(R.drawable.ic_more,"Gallery options",INK,this::menu));}
    }
    String titleText(){return selecting?selected.size()+" selected":trashMode?"Trash":!album.isEmpty()?albumName:tab.equals("albums")?"Albums":tab.equals("favourites")?"Favourites":"Gallery";}
    void drawFooter(){footer.removeAllViews();if(selecting){if(trashMode){footer.addView(navButton(R.drawable.ic_restore,"Restore",false,()->trashRequest(selectedPhotos(),false)),new LinearLayout.LayoutParams(0,-1,1));}else{
            footer.addView(navButton(R.drawable.ic_share,"Share",false,()->share(selectedPhotos())),new LinearLayout.LayoutParams(0,-1,1));
            footer.addView(navButton(R.drawable.ic_heart,"Favourite",false,()->{toggleFav(selectedPhotos());exitSelection();}),new LinearLayout.LayoutParams(0,-1,1));
            footer.addView(navButton(R.drawable.ic_trash,"Delete",false,()->trashRequest(selectedPhotos(),true)),new LinearLayout.LayoutParams(0,-1,1));}}
        else for(String key:new String[]{"photos","albums","favourites","trash"}){int res=key.equals("photos")?R.drawable.ic_grid:key.equals("albums")?R.drawable.ic_albums:key.equals("trash")?R.drawable.ic_trash:R.drawable.ic_heart;String label=key.equals("photos")?"Photos":key.equals("albums")?"Albums":key.equals("trash")?"Trash":"Favourites";footer.addView(navButton(res,label,key.equals("trash")?trashMode:!trashMode&&tab.equals(key),()->switchTab(key)),new LinearLayout.LayoutParams(0,-1,1));}}
    View navButton(int res,String label,boolean active,Runnable run){LinearLayout c=col();c.setGravity(Gravity.CENTER);ImageView i=new ImageView(this);i.setImageResource(res);i.setImageTintList(ColorStateList.valueOf(active?INK:MUTED));i.setScaleType(ImageView.ScaleType.CENTER_INSIDE);if(active)i.setBackground(rounded(GREY,18));c.addView(i,new LinearLayout.LayoutParams(dp(58),dp(30)));TextView t=text(label,12,active?INK:MUTED,active);t.setGravity(Gravity.CENTER);c.addView(t,new LinearLayout.LayoutParams(-1,-2));c.setContentDescription(label);GalleryMotion.ripple(c,false);c.setOnClickListener(v->run.run());return c;}
    void switchTab(String t){boolean changed=!tab.equals(t)||!album.isEmpty()||selecting||searching;hideKeyboard();tab=t;trashMode=t.equals("trash");album="";albumName="";searching=false;query="";selected.clear();selecting=false;resetAnchor();gallery(false);if(changed)GalleryMotion.reveal(list,0);if(trashMode)refresh();}
    void menu(){String[] items=access()==1?new String[]{dense?"Standard grid":"Compact grid","Recently deleted","Select photos","Manage photo access","Refresh","About"}:new String[]{dense?"Standard grid":"Compact grid","Recently deleted","Select photos","Manage photo access","Refresh","About"};
        if(Build.VERSION.SDK_INT==29){items=Arrays.copyOf(items,items.length+1);items[items.length-1]=oneTapReady()?"One-tap delete: enabled":"Enable one-tap deletion";}
        new AlertDialog.Builder(this).setTitle("Gallery options").setItems(items,(d,idx)->{switch(idx){case 0:captureAnchor();dense=!dense;getPreferences(MODE_PRIVATE).edit().putBoolean("dense",dense).apply();gallery(true);break;case 1:switchTab("trash");break;case 2:if(tab.equals("albums")&&album.isEmpty()&&query.isEmpty())switchTab("photos");selecting=true;captureAnchor();gallery(true);break;case 3:if(Build.VERSION.SDK_INT>=34)askPermission();else startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));break;case 4:refresh();break;case 6:enableOneTap();break;default:message("Gallery 0.1.15\nPhotos stay on your device. Favourites are saved in this app. On Android 10, Recently deleted stores verified originals privately for ten days. Uninstalling or clearing app data removes the bin. Android 11+ uses the system trash. Photo editing opens an installed editor. No videos or cloud-only photos in this version.");}}).show();}
    boolean oneTapReady(){
        return Build.VERSION.SDK_INT==29&&Environment.isExternalStorageLegacy()
                &&checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED
                &&checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED
                &&checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    void enableOneTap(){
        if(Build.VERSION.SDK_INT!=29)return;
        if(oneTapReady()){showOneTapStatus();return;}
        new AlertDialog.Builder(this).setTitle("Enable one-tap deletion").setMessage("Android 10 can allow Gallery to read and write shared storage. This permission is broader than photo-only access. Gallery remains offline and changes only photos you select. The 10-day recovery bin stays active. Allow storage and photo metadata access once if Android offers them.").setNegativeButton("Cancel",null).setPositiveButton("Enable",(d,w)->{
            ArrayList<String> needed=new ArrayList<>();
            for(String perm:new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,Manifest.permission.WRITE_EXTERNAL_STORAGE,Manifest.permission.ACCESS_MEDIA_LOCATION})if(checkSelfPermission(perm)!=PackageManager.PERMISSION_GRANTED)needed.add(perm);
            if(needed.isEmpty())showOneTapStatus();else requestPermissions(needed.toArray(new String[0]),ONE_TAP_PERMISSION);
        }).show();
    }
    void showOneTapStatus(){
        if(oneTapReady())message("Storage permission granted. Tap Delete on a test screenshot; Android should allow Gallery to move it to the 10-day bin without a per-photo prompt.");
        else message("This phone has not granted legacy shared-storage access. You can check Settings → Apps → Gallery → Permissions → Storage. If Android still does not allow it, the required system approval remains. Do not uninstall Gallery: that would clear the recovery bin.");
    }
    boolean albumsMode(){return tab.equals("albums")&&album.isEmpty()&&!trashMode&&query.trim().isEmpty();}
    void updateRows(boolean keep){if(adapter==null)return;if(list instanceof PhotoGridList&&((PhotoGridList)list).dragging){((PhotoGridList)list).deferredRows=true;return;}ZoneId z=ZoneId.systemDefault();LocalDate now=LocalDate.now(z);
        shown=GalleryLogic.filtered(trashMode?deleted:GalleryLogic.without(photos,optimisticTrash),album,!trashMode&&tab.equals("favourites"),favourites,query,z,now);
        List<GridRow> rows=new ArrayList<>();boolean albums=albumsMode();int cols=dense?4:3;
        if(albums){List<Album> folders=new ArrayList<>();for(List<Photo> ps:GalleryLogic.group(shown,true,z,now).values())folders.add(new Album(ps));for(int i=0;i<folders.size();i+=2)rows.add(GridRow.albums(folders.subList(i,Math.min(i+2,folders.size()))));}
        else for(Map.Entry<String,List<Photo>> entry:GalleryLogic.group(shown,false,z,now).entrySet()){List<Photo> a=entry.getValue();rows.add(GridRow.heading(entry.getKey(),a.size()));for(int i=0;i<a.size();i+=cols)rows.add(GridRow.photos(a.subList(i,Math.min(i+cols,a.size())),cols));}
        if(!selected.isEmpty()){Set<String> valid=new HashSet<>();for(Photo p:shown)valid.add(p.uri);selected.retainAll(valid);}
        gridMotionGeneration++;adapter.rows=rows;adapter.notifyDataSetChanged();if(keep&&rows.size()>0)list.setSelectionFromTop(Math.min(anchorPos,rows.size()-1),anchorTop);else list.setSelection(0);
        if(rows.isEmpty()){empty.setText(!loadError.isEmpty()?loadError:loading&&!loaded?"Loading photos…":!query.isEmpty()?"No matching photos":trashMode&&legacyBusy&&!optimisticTrash.isEmpty()?"Moving photos to Trash…":trashMode?"No recently deleted photos":tab.equals("favourites")?"No favourites yet. Tap the heart on a photo.":"No photos available");empty.setVisibility(View.VISIBLE);}else empty.setVisibility(View.GONE);
        title.setText(titleText());
    }
    Map<String,int[]> visibleCellPositions(){
        Map<String,int[]> positions=new HashMap<>();
        if(list==null)return positions;
        for(int i=0;i<list.getChildCount();i++)if(list.getChildAt(i) instanceof GridLine){
            for(Cell c:((GridLine)list.getChildAt(i)).cells)if(c.boundPhoto!=null&&c.getVisibility()==View.VISIBLE){
                int[] xy=new int[2];c.getLocationOnScreen(xy);positions.put(c.boundPhoto.uri,xy);
            }
        }
        return positions;
    }
    void animateReflow(Map<String,int[]> before){
        if(list==null||before.isEmpty()||!GalleryMotion.enabled())return;
        ListView target=list;int generation=++gridMotionGeneration;
        target.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                if(target.getViewTreeObserver().isAlive())target.getViewTreeObserver().removeOnPreDrawListener(this);
                if(target!=list||generation!=gridMotionGeneration||!target.isAttachedToWindow())return true;
                for(int i=0;i<target.getChildCount();i++)if(target.getChildAt(i) instanceof GridLine){
                    for(Cell c:((GridLine)target.getChildAt(i)).cells)if(c.boundPhoto!=null&&c.getVisibility()==View.VISIBLE){
                        int[] old=before.get(c.boundPhoto.uri);if(old==null)continue;
                        int[] now=new int[2];c.getLocationOnScreen(now);GalleryMotion.reflow(c.frame,old[0]-now[0],old[1]-now[1]);
                    }
                }
                return true;
            }
        });
    }
    void updateSelection(){title.setText(titleText());refreshVisibleSelection();}
    void refreshVisibleSelection(){
        if(list==null)return;for(int i=0;i<list.getChildCount();i++)if(list.getChildAt(i) instanceof GridLine){
            GridLine line=(GridLine)list.getChildAt(i);if(!line.folders)for(Cell cell:line.cells)cell.updateSelectionState();
        }
    }
    void exitSelection(){captureAnchor();selected.clear();selecting=false;gallery(true);}
    void tap(Photo p){if(selecting){if(selected.contains(p.uri))selected.remove(p.uri);else selected.add(p.uri);updateSelection();return;}captureAnchor();hideKeyboard();viewSet=new ArrayList<>(shown);currentIndex=viewSet.indexOf(p);currentUri=p.uri;showViewer(GalleryMotion.OPEN);}
    void longTap(Photo p){
        if(!selecting){selecting=true;selected.add(p.uri);drawHeader();drawFooter();}
        else selected.add(p.uri);
        updateSelection();
    }
    List<Photo> selectedPhotos(){List<Photo> a=new ArrayList<>();for(Photo p:shown)if(selected.contains(p.uri))a.add(p);if(a.isEmpty())toast("Select photos first");return a;}
    void toggleFav(List<Photo> items){if(items.isEmpty())return;boolean all=true;for(Photo p:items)if(!favourites.contains(p.uri)){all=false;break;}for(Photo p:items)if(all)favourites.remove(p.uri);else favourites.add(p.uri);getPreferences(MODE_PRIVATE).edit().putStringSet("favourites",new HashSet<>(favourites)).apply();}
    void closeViewer(){currentUri=null;viewerGeneration++;cancelViewerQueue();viewSet.clear();gallery(true);GalleryMotion.reveal(list,0);}
    void afterConfirmedDelete(Set<String> removed){
        if(removed.isEmpty())return;
        trashMutationGeneration++;photos=new ArrayList<>(GalleryLogic.without(photos,removed));
        if(currentUri!=null&&!trashMode){
            int next=GalleryLogic.viewerIndexAfterRemoval(viewSet,currentUri,removed);
            viewSet.removeIf(p->removed.contains(p.uri));
            if(next<0)closeViewer();else{currentIndex=next;showViewer(GalleryMotion.DELETE);}
        }else if(selecting||adapter!=null){Map<String,int[]> before=visibleCellPositions();if(selecting)exitSelection();else{captureAnchor();updateRows(true);}animateReflow(before);}
    }
    void back(){if(currentUri!=null){closeViewer();return;}if(selecting){exitSelection();return;}if(searching){hideKeyboard();searching=false;query="";resetAnchor();gallery(false);return;}if(!album.isEmpty()){album="";albumName="";resetAnchor();gallery(false);return;}if(trashMode||!tab.equals("photos")){switchTab("photos");return;}super.onBackPressed();}
    @Override public void onBackPressed(){back();}

    static final class Album { final Photo cover;final int count;Album(List<Photo> p){cover=p.get(0);count=p.size();}}
    static final class GridRow {
        int type,cols,count;String label;List<Photo> photos;List<Album> albums;
        static GridRow heading(String label,int n){GridRow r=new GridRow();r.type=0;r.label=label;r.count=n;return r;}
        static GridRow photos(List<Photo> p,int cols){GridRow r=new GridRow();r.type=1;r.photos=p;r.cols=cols;return r;}
        static GridRow albums(List<Album> a){GridRow r=new GridRow();r.type=2;r.albums=a;r.cols=2;return r;}
    }
    final class Rows extends BaseAdapter {
        List<GridRow> rows=new ArrayList<>();
        public int getCount(){return rows.size();}public Object getItem(int pos){return rows.get(pos);}public long getItemId(int pos){return pos;}
        public int getViewTypeCount(){return 3;}public int getItemViewType(int pos){return rows.get(pos).type;}
        public boolean isEnabled(int p){return rows.get(p).type!=0;}public boolean areAllItemsEnabled(){return false;}
        public View getView(int pos,View old,android.view.ViewGroup parent){GridRow r=rows.get(pos);if(r.type==0){LinearLayout h=old instanceof LinearLayout?(LinearLayout)old:row();h.removeAllViews();h.setPadding(dp(16),dp(15),dp(16),dp(8));addWeighted(h,text(r.label,16,INK,true));h.addView(text(r.count+(r.count==1?" photo":" photos"),12,MUTED,false));return h;}
            GridLine g=old instanceof GridLine?(GridLine)old:new GridLine(r.type==2);g.bind(r,parent.getWidth());return g;
        }
    }
    final class GridLine extends LinearLayout{
        final boolean folders;final ArrayList<Cell> cells=new ArrayList<>();
        GridLine(boolean folders){super(MainActivity.this);this.folders=folders;setOrientation(HORIZONTAL);setGravity(Gravity.TOP);setPadding(dp(folders?16:3),0,dp(folders?16:3),dp(folders?12:3));}
        void bind(GridRow r,int width){
            int available=width>0?width:getResources().getDisplayMetrics().widthPixels;
            int gap=dp(folders?12:3),side=Math.max(dp(50),(available-getPaddingLeft()-getPaddingRight()-(r.cols-1)*gap)/r.cols);
            while(cells.size()<r.cols){Cell c=new Cell(folders);cells.add(c);addView(c);}
            while(cells.size()>r.cols){removeView(cells.remove(cells.size()-1));}
            for(int i=0;i<r.cols;i++){Cell c=cells.get(i);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i<r.cols-1)lp.rightMargin=gap;c.setLayoutParams(lp);
                if(folders){if(i<r.albums.size())c.bindAlbum(r.albums.get(i),side);else c.blank(side);}else{if(i<r.photos.size())c.bindPhoto(r.photos.get(i),side);else c.blank(side);}
            }
        }
    }
    /** Keeps the actual ListView and touch stream intact while selecting. */
    final class PhotoGridList extends ListView {
        final int slop=ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        boolean pending,dragging,deferredRows;
        float startX,startY,lastX,lastY;
        long downTime;
        int rangeAnchor=-1,rangeEnd=-1;
        final Map<String,Integer> rangeIndices=new HashMap<>();
        final List<String> rangeOrder=new ArrayList<>();
        final Set<String> priorSelection=new HashSet<>();
        final Runnable hold=()->{
            if(!pending||list!=this||!isAttachedToWindow())return;
            Cell target=cellAt(startX,startY);
            if(target==null||target.boundPhoto==null){pending=false;return;}
            Photo first=target.boundPhoto;
            rangeIndices.clear();rangeOrder.clear();for(int i=0;i<shown.size();i++){String uri=shown.get(i).uri;rangeIndices.put(uri,i);rangeOrder.add(uri);}
            Integer firstIndex=rangeIndices.get(first.uri);
            if(firstIndex==null){pending=false;return;}
            priorSelection.clear();priorSelection.addAll(selected);
            rangeAnchor=rangeEnd=firstIndex;
            pending=false;dragging=true;
            MotionEvent cancel=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,startX,startY,0);
            super.dispatchTouchEvent(cancel);cancel.recycle();
            requestDisallowInterceptTouchEvent(true);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            longTap(first);
            postOnAnimation(this.edgeScroll);
        };
        final Runnable edgeScroll=new Runnable(){public void run(){
            if(!dragging||list!=PhotoGridList.this||!isAttachedToWindow())return;
            int edge=dp(56),height=getHeight(),delta=0;
            if(lastY<edge)delta=-Math.max(1,Math.round(dp(16)*Math.min(1f,(edge-lastY)/edge)));
            else if(lastY>height-edge)delta=Math.max(1,Math.round(dp(16)*Math.min(1f,(lastY-height+edge)/edge)));
            if(delta!=0&&canScrollList(delta)){
                scrollListBy(delta);selectAt(lastX,Math.max(1,Math.min(height-2,lastY)));
            }
            postOnAnimation(this);
        }};
        PhotoGridList(){super(MainActivity.this);}
        Cell cellAt(float x,float y){
            if(x<0||y<0||x>=getWidth()||y>=getHeight())return null;
            for(int i=0;i<getChildCount();i++){
                View row=getChildAt(i);
                if(!(row instanceof GridLine)||((GridLine)row).folders||y<row.getTop()||y>=row.getBottom())continue;
                for(Cell c:((GridLine)row).cells){
                    float cx=row.getLeft()+c.getLeft(),cy=row.getTop()+c.getTop();
                    if(c.getVisibility()==VISIBLE&&c.boundPhoto!=null&&x>=cx&&x<cx+c.getWidth()&&y>=cy&&y<cy+c.getHeight())return c;
                }
            }
            return null;
        }
        void selectAt(float x,float y){
            Cell cell=cellAt(x,y);if(cell==null)return;
            Integer end=rangeIndices.get(cell.boundPhoto.uri);if(end==null||end==rangeEnd)return;
            SelectionRange.adjust(rangeOrder,selected,priorSelection,rangeAnchor,rangeEnd,end);
            rangeEnd=end;updateSelection();
        }
        void selectPath(float x,float y){lastX=x;lastY=y;selectAt(x,y);}
        void cancelHold(){pending=false;removeCallbacks(hold);}
        void finishDrag(){
            cancelHold();dragging=false;rangeAnchor=rangeEnd=-1;rangeIndices.clear();rangeOrder.clear();priorSelection.clear();removeCallbacks(edgeScroll);requestDisallowInterceptTouchEvent(false);
            if(deferredRows){deferredRows=false;if(list==this){captureAnchor();updateRows(true);}}
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                finishDrag();startX=lastX=e.getX();startY=lastY=e.getY();downTime=e.getDownTime();
                if(cellAt(startX,startY)!=null){pending=true;postDelayed(hold,ViewConfiguration.getLongPressTimeout());}
            }
            if(dragging){
                if(action==MotionEvent.ACTION_MOVE&&e.getPointerCount()==1)selectPath(e.getX(),e.getY());
                else if(action==MotionEvent.ACTION_UP){selectPath(e.getX(),e.getY());finishDrag();}
                else if(action==MotionEvent.ACTION_CANCEL)finishDrag();
                return true;
            }
            if(action==MotionEvent.ACTION_MOVE&&(Math.abs(e.getX()-startX)>slop||Math.abs(e.getY()-startY)>slop))cancelHold();
            else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN)cancelHold();
            return super.dispatchTouchEvent(e);
        }
        @Override protected void onDetachedFromWindow(){cancelHold();removeCallbacks(edgeScroll);dragging=false;deferredRows=false;super.onDetachedFromWindow();}
    }
    final class Cell extends LinearLayout {
        final FrameLayout frame;final ImageView photo,checkbox;final TextView badge,label,sub;final boolean folders;Photo boundPhoto;
        Cell(boolean f){super(MainActivity.this);folders=f;setOrientation(VERTICAL);frame=new FrameLayout(MainActivity.this);frame.setBackgroundColor(GREY);addView(frame,new LinearLayout.LayoutParams(-1,dp(96)));
            photo=new ImageView(MainActivity.this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);frame.addView(photo,new FrameLayout.LayoutParams(-1,-1));
            badge=text("",12,WHITE,true);badge.setGravity(Gravity.CENTER);badge.setPadding(dp(5),dp(3),dp(5),dp(3));badge.setBackground(rounded(0xbb171717,16));FrameLayout.LayoutParams b=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);b.setMargins(dp(5),dp(5),dp(5),dp(5));frame.addView(badge,b);
            checkbox=new ImageView(MainActivity.this);checkbox.setScaleType(ImageView.ScaleType.FIT_CENTER);checkbox.setPadding(dp(3),dp(3),dp(3),dp(3));checkbox.setImageTintList(ColorStateList.valueOf(WHITE));checkbox.setVisibility(GONE);checkbox.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams cb=new FrameLayout.LayoutParams(dp(23),dp(23),Gravity.TOP|Gravity.RIGHT);cb.setMargins(dp(6),dp(6),dp(6),dp(6));frame.addView(checkbox,cb);
            label=text("",15,INK,true);sub=text("",12,MUTED,false);if(f){label.setPadding(0,dp(7),0,0);label.setSingleLine(true);label.setEllipsize(TextUtils.TruncateAt.END);addView(label);addView(sub);}
        }
        void common(Photo p,int side){setVisibility(VISIBLE);frame.setLayoutParams(new LinearLayout.LayoutParams(-1,side));GalleryMotion.reset(frame);GalleryMotion.reset(photo);GalleryMotion.reset(checkbox);checkbox.setVisibility(GONE);setSelected(false);loadThumb(p,photo,Math.max(160,side));setContentDescription(p.name);}
        void bindAlbum(Album a,int side){boundPhoto=null;common(a.cover,side);badge.setText(String.valueOf(a.count));badge.setVisibility(VISIBLE);label.setText(a.cover.album);sub.setText(a.count+(a.count==1?" photo":" photos"));setContentDescription(a.cover.album+", "+a.count+" photos");setOnClickListener(v->{album=a.cover.albumKey;albumName=a.cover.album;resetAnchor();gallery(false);GalleryMotion.reveal(list,0);});setOnLongClickListener(null);}
        void bindPhoto(Photo p,int side){
            boundPhoto=p;common(p,side);long days=LocalTrash.isLocal(p)?TrashRules.daysLeft(p.modified,System.currentTimeMillis()):-1;
            badge.setText(LocalTrash.isLocal(p)?(days<0?"Recovery":days+"d"):favourites.contains(p.uri)?"♥":"");
            updateSelectionState(false);setOnClickListener(v->tap(p));setOnLongClickListener(v->{longTap(p);return true;});
        }
        void updateSelectionState(){updateSelectionState(true);}
        void updateSelectionState(boolean animate){
            Photo p=boundPhoto;if(p==null)return;boolean checked=selected.contains(p.uri);boolean wasVisible=checkbox.getVisibility()==VISIBLE,changed=isSelected()!=checked;
            badge.setVisibility(!selecting&&(LocalTrash.isLocal(p)||favourites.contains(p.uri))?VISIBLE:GONE);
            if(selecting){GradientDrawable box=rounded(checked?INK:0x33000000,4);box.setStroke(dp(1.8f),WHITE);checkbox.setBackground(box);checkbox.setImageResource(checked?R.drawable.ic_check:0);checkbox.setVisibility(VISIBLE);if(animate&&changed)GalleryMotion.tile(photo,checked);else if(!animate){photo.setAlpha(checked?.88f:1f);photo.setScaleX(checked?.95f:1f);photo.setScaleY(checked?.95f:1f);}if(animate&&!wasVisible)GalleryMotion.reveal(checkbox,0);setSelected(checked);setContentDescription(p.name+(checked?", selected":", not selected"));}
            else{checkbox.setVisibility(GONE);if(animate&&changed)GalleryMotion.tile(photo,false);else GalleryMotion.reset(photo);setSelected(false);setContentDescription(p.name);}
        }
        void blank(int side){GalleryMotion.reset(frame);GalleryMotion.reset(photo);GalleryMotion.reset(checkbox);boundPhoto=null;setVisibility(INVISIBLE);frame.setLayoutParams(new LinearLayout.LayoutParams(-1,side));photo.setTag(null);photo.setImageDrawable(null);setOnClickListener(null);setOnLongClickListener(null);}
    }
    void loadThumb(Photo p,ImageView v,int side){int size=Math.min(512,Math.max(160,side));String key=p.uri+"|"+p.modified+"|"+size;v.setTag(key);Bitmap existing=cache.get(key);if(existing!=null){v.setImageBitmap(existing);return;}v.setImageDrawable(null);
        thumbs.execute(()->{if(!key.equals(v.getTag())||destroyed)return;Bitmap b=null;try{if(LocalTrash.isLocal(p)){b=ImageDecoder.decodeBitmap(LocalTrash.source(this,p),(decoder,info,source)->{int w=info.getSize().getWidth(),h=info.getSize().getHeight();float ratio=Math.min(1f,(float)size/Math.max(w,h));decoder.setTargetSize(Math.max(1,Math.round(w*ratio)),Math.max(1,Math.round(h*ratio)));decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});}else b=getContentResolver().loadThumbnail(Uri.parse(p.uri),new android.util.Size(size,size),null);}catch(Exception|OutOfMemoryError ignored){}if(b!=null){cache.put(key,b);Bitmap done=b;main.post(()->{if(!destroyed&&key.equals(v.getTag()))v.setImageBitmap(done);});}});
    }

    void cancelViewerQueue(){viewerIO.getQueue().clear();prefetchIO.getQueue().clear();}
    void clearImageCaches(){cache.evictAll();previews.evictAll();fullFrames.evictAll();}
    String frameKey(Photo p){return p.uri+"|"+p.modified+"|"+p.size+"|"+p.width+"x"+p.height;}
    Bitmap cachedPreview(Photo p){
        Bitmap best=previews.get(frameKey(p));if(best!=null)return best;
        String prefix=p.uri+"|"+p.modified+"|";
        for(Map.Entry<String,Bitmap> entry:cache.snapshot().entrySet()){
            Bitmap b=entry.getValue();
            if(entry.getKey().startsWith(prefix)&&(LocalTrash.isLocal(p)||PreviewPolicy.sameAspect(p.width,p.height,b.getWidth(),b.getHeight()))
                &&(best==null||b.getWidth()*b.getHeight()>best.getWidth()*best.getHeight()))best=b;
        }
        return best;
    }
    Bitmap decodeFrame(Photo p,int target){
        try{return decodeFrame(LocalTrash.source(this,p),target);}
        catch(Exception|OutOfMemoryError ignored){return null;}
    }
    static Bitmap decodeFrame(ImageDecoder.Source source,int target)throws Exception{
        return ImageDecoder.decodeBitmap(source,(decoder,i,src)->{int w=i.getSize().getWidth(),h=i.getSize().getHeight();
            float ratio=Math.min(1f,(float)target/Math.max(w,h));
            decoder.setTargetSize(Math.max(1,Math.round(w*ratio)),Math.max(1,Math.round(h*ratio)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_DEFAULT);
        });
    }
    void prefetchNeighbours(int generation){
        for(int offset:new int[]{1,-1}){
            int i=currentIndex+offset;if(i<0||i>=viewSet.size())continue;
            Photo neighbour=viewSet.get(i);String key=frameKey(neighbour);
            if(fullFrames.get(key)!=null||previews.get(key)!=null||cachedPreview(neighbour)!=null)continue;
            prefetchIO.execute(()->{if(generation!=viewerGeneration||destroyed)return;
                Bitmap result=decodeFrame(neighbour,640);
                if(result!=null)main.post(()->{if(!destroyed&&generation==viewerGeneration)previews.put(key,result);});
            });
        }
    }
    void showViewer(){showViewer(GalleryMotion.NONE);}
    void showViewer(int motion){
        if(currentIndex<0||currentIndex>=viewSet.size()){closeViewer();return;}
        Photo p=viewSet.get(currentIndex);currentUri=p.uri;int generation=++viewerGeneration;cancelViewerQueue();
        if(viewerStage==null){
            base(true);adapter=null;list=null;
            LinearLayout h=row();pad(h,8,5);addIcon(h,icon(R.drawable.ic_back,"Back to gallery",WHITE,this::closeViewer));
            viewerInfo=col();addWeighted(h,viewerInfo);viewerDetails=icon(R.drawable.ic_info,"Photo details",WHITE,()->{});addIcon(h,viewerDetails);root.addView(h);
            viewerStage=new FrameLayout(this);root.addView(viewerStage,new LinearLayout.LayoutParams(-1,0,1));
            viewerTools=row();pad(viewerTools,8,5);root.addView(viewerTools);
        }
        viewerInfo.removeAllViews();viewerInfo.addView(text(GalleryLogic.day(p,ZoneId.systemDefault(),LocalDate.now()),16,WHITE,true));
        if(LocalTrash.isLocal(p))viewerInfo.addView(text(LocalTrash.retention(this,p),12,0xffaaaaaa,false));
        viewerDetails.setOnClickListener(view->details(p));
        viewerStage.removeAllViews();ZoomPhoto v=new ZoomPhoto();viewerStage.addView(v,new FrameLayout.LayoutParams(-1,-1));TextView status=text("",14,0xffaaaaaa,false);status.setGravity(Gravity.CENTER);status.setVisibility(View.GONE);viewerStage.addView(status,new FrameLayout.LayoutParams(-1,-1));
        String key=frameKey(p);Bitmap full=fullFrames.get(key),first=full!=null?full:cachedPreview(p);
        if(first!=null){v.setImageBitmap(first);v.animateArrival(motion);}
        if(full==null)viewerIO.execute(()->{
            if(generation!=viewerGeneration||destroyed)return;
            if(first==null){
                Bitmap preview=decodeFrame(p,640);
                if(preview!=null)main.post(()->{if(!destroyed&&generation==viewerGeneration){previews.put(key,preview);v.setImageBitmap(preview);v.animateArrival(motion);}});
            }
            if(generation!=viewerGeneration||destroyed)return;
            Bitmap result=decodeFrame(p,2560);
            main.post(()->{
                if(destroyed||generation!=viewerGeneration)return;
                if(result!=null){boolean had=v.hasImage();fullFrames.put(key,result);v.upgradeImageBitmap(result);if(!had)v.animateArrival(motion);}
                else if(v.hasImage()){toast("Couldn't load a sharper preview");}
                else{status.setText("Unable to open this photo");status.setVisibility(View.VISIBLE);}
            });
        });
        prefetchNeighbours(generation);
        viewerTools.removeAllViews();if(trashMode)viewerTools.addView(darkTool(R.drawable.ic_restore,"Restore",()->trashRequest(List.of(p),false)),new LinearLayout.LayoutParams(0,dp(64),1));
        else{
            viewerTools.addView(darkTool(R.drawable.ic_share,"Share",()->share(List.of(p))),new LinearLayout.LayoutParams(0,dp(64),1));
            viewerTools.addView(darkTool(R.drawable.ic_edit,"Edit",()->edit(p)),new LinearLayout.LayoutParams(0,dp(64),1));
            LinearLayout heart=(LinearLayout)darkTool(R.drawable.ic_heart,favourites.contains(p.uri)?"Favourited":"Favourite",()->{});
            heart.setOnClickListener(view->{toggleFav(List.of(p));String label=favourites.contains(p.uri)?"Favourited":"Favourite";((TextView)heart.getChildAt(1)).setText(label);heart.setContentDescription(label);GalleryMotion.pulse(heart.getChildAt(0));});
            viewerTools.addView(heart,new LinearLayout.LayoutParams(0,dp(64),1));
            viewerTools.addView(darkTool(R.drawable.ic_trash,"Delete",()->trashRequest(List.of(p),true)),new LinearLayout.LayoutParams(0,dp(64),1));
        }
    }
    View darkTool(int res,String label,Runnable run){LinearLayout c=col();c.setGravity(Gravity.CENTER);ImageView i=new ImageView(this);i.setImageResource(res);i.setImageTintList(ColorStateList.valueOf(WHITE));c.addView(i,new LinearLayout.LayoutParams(dp(26),dp(26)));TextView t=text(label,12,WHITE,false);t.setGravity(Gravity.CENTER);t.setPadding(0,dp(5),0,0);c.addView(t,new LinearLayout.LayoutParams(-1,-2));c.setContentDescription(label);GalleryMotion.ripple(c,true);c.setOnClickListener(v->run.run());return c;}
    void step(int delta){int next=currentIndex+delta;if(next<0||next>=viewSet.size())return;currentIndex=next;showViewer(delta>0?GalleryMotion.NEXT:GalleryMotion.PREVIOUS);}
    final class ZoomPhoto extends ZoomPhotoView{
        ZoomPhoto(){super(MainActivity.this);setContentDescription("Photo viewer. Swipe to change photos, pinch or double tap to zoom.");}
        @Override boolean onSwipe(int delta){step(delta);return true;}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            info.setScrollable(viewSet.size()>1);
            if(currentIndex>0)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            if(currentIndex>=0&&currentIndex<viewSet.size()-1)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        }
        @Override public boolean performAccessibilityAction(int action,Bundle args){
            if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD&&currentIndex>=0&&currentIndex<viewSet.size()-1){step(1);return true;}
            if(action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD&&currentIndex>0){step(-1);return true;}
            return super.performAccessibilityAction(action,args);
        }
    }
    void details(Photo p){String date=p.date>0?DateTimeFormatter.ofPattern("d MMM uuuu, h:mm a").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(p.date)):"Unknown";String size=p.size>=1024*1024?String.format(Locale.getDefault(),"%.1f MB",p.size/1048576.0):String.format(Locale.getDefault(),"%.0f KB",p.size/1024.0);
        new AlertDialog.Builder(this).setTitle("Photo details").setMessage("Filename\n"+p.name+"\n\nDate\n"+date+"\n\nDimensions\n"+p.width+" × "+p.height+" px\n\nSize\n"+size+"\n\nType\n"+p.mime+"\n\nFolder\n"+p.path).setPositiveButton("Done",null).show();}
    void share(List<Photo> ps){if(ps.isEmpty())return;ArrayList<Uri> uris=new ArrayList<>();for(Photo p:ps)uris.add(Uri.parse(p.uri));Intent i=new Intent(uris.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE);i.setType("image/*");if(uris.size()==1)i.putExtra(Intent.EXTRA_STREAM,uris.get(0));else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);ClipData clip=ClipData.newRawUri("Photos",uris.get(0));for(int n=1;n<uris.size();n++)clip.addItem(new ClipData.Item(uris.get(n)));i.setClipData(clip);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(Intent.createChooser(i,"Share photos"));}catch(Exception e){toast("No sharing app found");}}
    void edit(Photo p){Intent i=new Intent(Intent.ACTION_EDIT).setDataAndType(Uri.parse(p.uri),p.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(Intent.createChooser(i,"Edit photo"));}catch(Exception e){message("No compatible photo editor is installed.");}}
    void trashRequest(List<Photo> ps,boolean trash){
        if(ps.isEmpty())return;
        if(list instanceof PhotoGridList&&((PhotoGridList)list).dragging)((PhotoGridList)list).finishDrag();
        if(legacyBusy){
            if(trash&&Build.VERSION.SDK_INT==29&&oneTapReady()&&!optimisticTrash.isEmpty()&&legacyPending==null){queueOptimistic(ps);return;}
            toast("A bin operation is already running");return;
        }
        if(trash&&Build.VERSION.SDK_INT<30){startLegacyTrash(ps);return;}
        if(!trash){boolean some=false,all=true;for(Photo p:ps){if(LocalTrash.isLocal(p))some=true;else all=false;}if(some&&!all){message("Select local recovery copies and Android system trash separately.");return;}if(all){startLegacyRestore(ps);return;}}
        if(Build.VERSION.SDK_INT<30){message("This item cannot be restored here.");return;}
        if(ps.size()>1000){message("Select no more than 1,000 photos at once.");return;}
        ArrayList<Uri> uris=new ArrayList<>();for(Photo p:ps)uris.add(Uri.parse(p.uri));
        if(trash){requestSystemTrash(uris,true);return;}
        new AlertDialog.Builder(this).setTitle("Restore photos?").setMessage("Restore "+ps.size()+(ps.size()==1?" photo.":" photos.")).setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->requestSystemTrash(uris,false)).show();
    }
    void requestSystemTrash(ArrayList<Uri> uris,boolean trash){
        try{if(!systemPending.isEmpty())return;systemDeleting=trash;for(Uri uri:uris)systemPending.add(uri.toString());PendingIntent pi=MediaStore.createTrashRequest(getContentResolver(),uris,trash);startIntentSenderForResult(pi.getIntentSender(),TRASH,null,0,0,0);}catch(Exception e){systemPending.clear();message("Android could not start this request. No confirmation was received.");}
    }
    void startLegacyTrash(List<Photo> ps){
        if(legacyBusy||ps.isEmpty())return;
        legacyQueue.clear();legacyRemoved.clear();optimisticTrash.clear();legacyMoved=0;legacyBusy=true;
        if(oneTapReady()){
            queueOptimistic(ps);legacyNext();
        }else{
            legacyQueue.addAll(ps);
            if(checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.ACCESS_MEDIA_LOCATION},LEGACY_PERMISSION);
            else legacyNext();
        }
    }
    void queueOptimistic(List<Photo> requested){
        Set<String> added=new HashSet<>();
        for(Photo p:requested)if(!LocalTrash.isLocal(p)&&optimisticTrash.add(p.uri)){legacyQueue.addLast(p);added.add(p.uri);}
        if(added.isEmpty())return;
        if(currentUri!=null&&!trashMode){
            int next=GalleryLogic.viewerIndexAfterRemoval(viewSet,currentUri,added);
            viewSet.removeIf(p->added.contains(p.uri));
            if(next<0)closeViewer();else{boolean changed=added.contains(currentUri);currentIndex=next;if(changed)showViewer(GalleryMotion.DELETE);}
        }else{
            Map<String,int[]> before=visibleCellPositions();captureAnchor();selected.removeAll(added);selecting=false;
            if(searching||header==null||footer==null||adapter==null)gallery(true);else{drawHeader();drawFooter();updateRows(true);}
            animateReflow(before);
        }
        toast("Moving "+added.size()+(added.size()==1?" photo":" photos")+" to Trash");
    }
    void legacyNext(){
        if(destroyed)return;Photo p=legacyQueue.pollFirst();
        if(p==null){legacyFinish(null);return;}
        io.execute(()->{LocalTrash.Entry e=null;try{e=LocalTrash.stage(this,p);LocalTrash.deleteOriginal(this,e);main.post(()->{legacyRemoved.add(p.uri);legacyMoved++;legacyPending=null;legacyNext();});}
            catch(RecoverableSecurityException ask){final LocalTrash.Entry stored=e;main.post(()->{if(destroyed)return;if(stored==null){legacyFinish("Couldn't prepare the recovery copy. No further photos were changed.");return;}legacyPending=stored;try{startIntentSenderForResult(ask.getUserAction().getActionIntent().getIntentSender(),LEGACY_DELETE,null,0,0,0);}catch(Exception err){io.execute(()->{LocalTrash.cancel(this,stored);main.post(()->legacyFinish("Android couldn't request approval. No further photos were changed."));});}});}
            catch(Exception err){final LocalTrash.Entry staged=e; if(staged!=null)LocalTrash.cancel(this,staged);main.post(()->legacyFinish("Could not safely move this photo. Any uncertain recovery copy remains in Recently deleted."));}
        });
    }
    void legacyFinish(String error){
        if(destroyed)return;
        boolean optimistic=!optimisticTrash.isEmpty();
        legacyQueue.clear();legacyPending=null;legacyBusy=false;
        if(optimistic){
            // Pending-only items reappear on failure or cancellation; only verified moves
            // are removed from the underlying snapshot. A stale query cannot undo this.
            optimisticTrash.clear();trashMutationGeneration++;
            photos=new ArrayList<>(GalleryLogic.without(photos,legacyRemoved));
            selected.removeAll(legacyRemoved);
            if(adapter!=null){captureAnchor();updateRows(true);}
            for(LruCache<String,Bitmap> images:Arrays.asList(cache,previews,fullFrames))for(String key:images.snapshot().keySet()){
                int split=key.indexOf('|');if(split>=0&&legacyRemoved.contains(key.substring(0,split)))images.remove(key);
            }
        }else if(legacyMoved>0)afterConfirmedDelete(legacyRemoved);
        legacyRemoved.clear();refreshAgain=false;refresh();
        if(error!=null)message(error+(legacyMoved>0?" "+legacyMoved+" photo(s) moved successfully.":""));
    }
    void startLegacyRestore(List<Photo> ps){
        new AlertDialog.Builder(this).setTitle("Restore photos?").setMessage("Restore "+ps.size()+(ps.size()==1?" photo":" photos")+" to the original folder. Recovery copies are removed only after verification.").setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->{
            legacyBusy=true;io.execute(()->{int n=0;for(Photo p:ps)try{LocalTrash.restore(this,p);n++;}catch(Exception err){break;}final int restored=n;main.post(()->{if(destroyed)return;legacyBusy=false;clearImageCaches();if(currentUri!=null)closeViewer();else if(selecting)exitSelection();refresh();if(restored==ps.size())toast("Restored "+restored+" photo(s)");else message("Restored "+restored+" of "+ps.size()+". The remaining photos are kept in Recently deleted; check storage and photo location permission.");});});
        }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
        if(request==LEGACY_DELETE){LocalTrash.Entry stored=legacyPending;legacyPending=null;if(stored==null){legacyFinish(null);return;}io.execute(()->{if(result!=RESULT_OK){LocalTrash.cancel(this,stored);main.post(()->legacyFinish(null));return;}try{LocalTrash.deleteOriginal(this,stored);main.post(()->{legacyRemoved.add(stored.original().toString());legacyMoved++;legacyNext();});}catch(Exception err){LocalTrash.cancel(this,stored);main.post(()->legacyFinish("Android did not confirm safe removal. Any uncertain recovery copy is retained."));}});return;}
        if(request==TRASH){Set<String> confirmed=new HashSet<>(systemPending);systemPending.clear();if(result==RESULT_OK){clearImageCaches();if(systemDeleting)afterConfirmedDelete(confirmed);else if(currentUri!=null)closeViewer();else if(selecting)exitSelection();}refresh();}}
}
