package ch.scootnav.bridge;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.text.InputFilter;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.*;
public final class MainActivity extends Activity {
 private static final String[] LANG_CODES={"system","fr","en","de","es","it"};
 private static final String[] LANG_NAMES={"English"};
 private void applySavedLocale(){
  String code=getSharedPreferences("g3",MODE_PRIVATE).getString("lang","system");
  if(code==null||code.equals("system")) return;
  java.util.Locale locale=java.util.Locale.forLanguageTag(code);
  java.util.Locale.setDefault(locale);
  android.content.res.Configuration config=new android.content.res.Configuration(getResources().getConfiguration());
  config.setLocale(locale);
  getResources().updateConfiguration(config,getResources().getDisplayMetrics());
 }
 private void pickLanguage(){
  String current=getSharedPreferences("g3",MODE_PRIVATE).getString("lang","system");
  int checked=0; for(int i=0;i<LANG_CODES.length;i++) if(LANG_CODES[i].equals(current)) checked=i;
  final int[] sel={checked};
  new AlertDialog.Builder(this).setTitle("Language / Language")
   .setSingleChoiceItems(LANG_NAMES,checked,(d,w)->sel[0]=w)
   .setPositiveButton("OK",(d,w)->{getSharedPreferences("g3",MODE_PRIVATE).edit().putString("lang",LANG_CODES[sel[0]]).apply(); recreate();})
   .setNegativeButton("Cancel",null).show();
 }
 /** Last values confirmed by the scooter in this connection; 0 / -1 = unknown. */
 static volatile int knownLevel,knownRange=-1;static volatile String settingsNote="";
 /** Sound jobs run on the service worker; these carry their result to the UI. */
 static volatile boolean soundBusy,soundCancel;static volatile int soundDone,soundTotal,previousKey=-1,keyRead=-1;static volatile String soundNote="",keyNote="",bitsNote="";
 private static final int PRIMARY=0,SECONDARY=1,DANGER_BUTTON=2,TONAL=3,SELECTED=4;
 private static final int OFFLINE=0,CONNECTING=1,PAIRING=2,CONNECTED=3,NAVIGATING=4,FAILED=5;
 private int BG,SURFACE,SURFACE2,BORDER,BORDER_STRONG,TEXT,MUTED,ACCENT,ACCENT_STRONG,ACCENT_SOFT,ON_ACCENT,DANGER,DANGER_SOFT,SUCCESS,SUCCESS_SOFT,WARN,WARN_SOFT,LOG_BG,LOG_TEXT;
 private boolean night;
 private TextView keyButton,chip,statusTitle,statusDetail,primary,search,repair,scanLabel,setupSummary,navMain,navRoad,navMeta,manualState,manualStop,settingsInfo,logView,logToggle;
 private LinearLayout statusBox,secondaryRow,devices,scanRow,maneuver,setupBody,tabDrive,tabSound;private TurnIcon turn;private Switch automatic;
 private TextView tabDriveBtn,tabSoundBtn; private int selectedTab=0;
 private final TextView[] levels=new TextView[3],ranges=new TextView[2];private final List<View> needsConnection=new ArrayList<>();
 private Step bluetoothStep,listenerStep,batteryStep;private boolean logExpanded,wasConnected;private String shownLog="";private int primaryMode;
 private BluetoothLeScanner scanner;private boolean scanning,showAll,searched;private TextView showAllButton;private final Set<String> seen=new HashSet<>();private final Handler handler=new Handler(Looper.getMainLooper());
 private final Runnable refresh=new Runnable(){public void run(){render();handler.postDelayed(this,1000);}};
 private final ScanCallback scan=new ScanCallback(){@Override public void onScanResult(int type,ScanResult result){runOnUiThread(()->found(result));}@Override public void onScanFailed(int code){runOnUiThread(()->{scanning=false;notice( "Bluetooth scan failed: "+code);render();});}};
 private static final android.os.ParcelUuid NORDIC=android.os.ParcelUuid.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e"),NINEBOT=android.os.ParcelUuid.fromString("6e400001-0000-0000-006e-696e65626f74");
 /** Register meanings (0x6E, 0x2F bit 4) come from the official G3 configuration; other models such as the F3 are read-only. */
 private static boolean isG3(String name){return name!=null&&name.startsWith("1C");}
 private static boolean writable(){return isG3(ConnectService.deviceName);}
 private static final class Step {String number;TextView badge,title,sub,action;}

 @Override public void onCreate(Bundle saved){
  applySavedLocale();
  night=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
  setTheme(night?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  super.onCreate(saved);palette();systemBars();
  LinearLayout column=new LinearLayout(this);column.setOrientation(LinearLayout.VERTICAL);int pad=dp(16);
  column.setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(pad+insets.getSystemWindowInsetLeft(),dp(8)+insets.getSystemWindowInsetTop(),pad+insets.getSystemWindowInsetRight(),dp(24)+insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});
  ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setClipToPadding(false);scroll.addView(column);setContentView(scroll);
  header(column);
  tabBar(column);
  tabDrive=vertical(); tabSound=vertical(); column.addView(tabDrive); column.addView(tabSound);
  scooterCard(tabDrive); telemetryCard(tabDrive); navigationCard(tabDrive); handlebarCard(tabDrive); settingsCard(tabDrive); setupCard(tabDrive);
  // Advanced (hidden by default)
  LinearLayout advWrap=vertical(); tabDrive.addView(advWrap);
  TextView advToggle=button("Advanced options",SECONDARY,()->{boolean show=advWrap.getChildCount()>1 && advWrap.getChildAt(1).getVisibility()!=View.VISIBLE; for(int i=1;i<advWrap.getChildCount();i++) advWrap.getChildAt(i).setVisibility(show?View.VISIBLE:View.GONE); ((TextView)advWrap.getChildAt(0)).setText(show?"Hide advanced options":"Advanced options");});
  advWrap.addView(advToggle); ((LinearLayout.LayoutParams)advToggle.getLayoutParams()).topMargin=dp(10);
  LinearLayout advBody=vertical(); advWrap.addView(advBody); advBody.setVisibility(View.GONE);
  infoCard(advBody); logCard(advBody);
  soundCard(tabSound);
  showTab(0);
  ConnectService.log("NinePNJ opened · Android "+Build.VERSION.RELEASE);
  maybeOnboarding();
 }
 private void maybeOnboarding(){
  android.content.SharedPreferences p=getSharedPreferences("g3",MODE_PRIVATE);
  if(p.getBoolean("onboarded",false)) return;
  new AlertDialog.Builder(this).setTitle("Welcome to NinePNJ")
   .setMessage("This app connects your Ninebot to Bluetooth and shows Google Maps navigation on the scooter display.\n\nAllow: Bluetooth, notifications (to read Google Maps), and disable battery optimization for stability.\n\nImportant: pairing creates a new key on the scooter (the official Segway app may require pairing again). You can copy the pairing key from the app to save it.\n\nSafety: no speed/region/motor power changes. Writes (sound/button/volume) are blocked while moving.\n\nSounds: on public roads (CH/EU) only the mechanical bell is allowed. Custom sounds = private property/stopped only.")
   .setPositiveButton("Got it",(d,w)->p.edit().putBoolean("onboarded",true).apply())
   .setCancelable(false).show();
 }

 // ── Farben und Systemleisten ─────────────────────────────
 private void palette(){
  if(night){BG=0xFF101214;SURFACE=0xFF171A1D;SURFACE2=0xFF1D2126;BORDER=0xFF2A2F35;BORDER_STRONG=0xFF3A4148;TEXT=0xFFF1F3F5;MUTED=0xFFA0A8B0;ACCENT=0xFFECEFF1;ACCENT_STRONG=0xFFFFFFFF;ACCENT_SOFT=0xFF23282D;ON_ACCENT=0xFF111315;DANGER=0xFFE06A5F;DANGER_SOFT=0xFF2A1A19;SUCCESS=0xFF7BCB9A;SUCCESS_SOFT=0xFF16231C;WARN=0xFFE2B45A;WARN_SOFT=0xFF2A2416;LOG_BG=0xFF0C0E10;LOG_TEXT=0xFFD7DDE2;}
  else{BG=0xFFF6F7F8;SURFACE=0xFFFFFFFF;SURFACE2=0xFFF2F4F6;BORDER=0xFFE3E6EA;BORDER_STRONG=0xFFC9CFD6;TEXT=0xFF171A1D;MUTED=0xFF66707A;ACCENT=0xFF1F2328;ACCENT_STRONG=0xFF111315;ACCENT_SOFT=0xFFECEFF2;ON_ACCENT=0xFFFFFFFF;DANGER=0xFFB94A40;DANGER_SOFT=0xFFFBEAE8;SUCCESS=0xFF2E7D57;SUCCESS_SOFT=0xFFEAF5EF;WARN=0xFF9A6A1A;WARN_SOFT=0xFFF8F1E3;LOG_BG=0xFF111315;LOG_TEXT=0xFFDCE2E8;}
 }
 @SuppressWarnings("deprecation") private void systemBars(){
  Window w=getWindow();w.getDecorView().setBackgroundColor(BG);w.setStatusBarColor(BG);w.setNavigationBarColor(BG);
  if(!night)w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
 }


 private void tabBar(LinearLayout column){
  LinearLayout row=row(column,8); row.setPadding(0,dp(8),0,dp(8));
  tabDriveBtn=button("Ride",PRIMARY,()->showTab(0));
  tabSoundBtn=button("Sound Studio",SECONDARY,()->showTab(1));
  cell(row,tabDriveBtn); cell(row,tabSoundBtn);
 }
 private void showTab(int tab){
  selectedTab=tab;
  if(tabDrive!=null) tabDrive.setVisibility(tab==0?View.VISIBLE:View.GONE);
  if(tabSound!=null) tabSound.setVisibility(tab==1?View.VISIBLE:View.GONE);
  if(tabDriveBtn!=null){ tabDriveBtn.setBackground(shape(tab==0?ACCENT:SURFACE2,12,tab==0?0:BORDER)); tabDriveBtn.setTextColor(tab==0?ON_ACCENT:TEXT); }
  if(tabSoundBtn!=null){ tabSoundBtn.setBackground(shape(tab==1?ACCENT:SURFACE2,12,tab==1?0:BORDER)); tabSoundBtn.setTextColor(tab==1?ON_ACCENT:TEXT); }
 }
 // ── Kopf ─────────────────────────────────────────────────
 private void header(LinearLayout column){
  LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(2),dp(8),0,dp(4));column.addView(row);
  TextView logo=text("G3",14,TEXT,Typeface.DEFAULT_BOLD);logo.setGravity(Gravity.CENTER);logo.setBackground(shape(SURFACE2,8,BORDER));row.addView(logo,new LinearLayout.LayoutParams(dp(40),dp(40)));
  LinearLayout titles=vertical();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(12);row.addView(titles,lp);
  titles.addView(text("NinePNJ",19,TEXT,Typeface.DEFAULT_BOLD));titles.addView(text("Navigation G3 · Google Maps",12.5f,MUTED,null));
  chip=text("Hors ligne",13,MUTED,medium());chip.setPadding(dp(12),dp(6),dp(12),dp(6));chip.setCompoundDrawablePadding(dp(8));row.addView(chip);
  TextView langBtn=text("FR/EN",12,MUTED,medium());langBtn.setPadding(dp(10),dp(6),dp(10),dp(6));langBtn.setOnClickListener(v->pickLanguage());row.addView(langBtn);
 }

 // ── Connect trottinette ────────────────────────────────
 private void scooterCard(LinearLayout column){
  LinearLayout card=card(column);title(card,"Trottinette",null);
  statusBox=vertical();statusBox.setPadding(dp(14),dp(12),dp(14),dp(12));add(card,statusBox,12);
  statusTitle=text("",15.5f,TEXT,medium());statusBox.addView(statusTitle);statusDetail=text("",13.5f,MUTED,null);statusBox.addView(statusDetail);
  primary=button("Chercher la trottinette",PRIMARY,()->{if(primaryMode==0)disconnect();else if(primaryMode==1)last(false);else{showAll=false;search();}});primary.setMinHeight(dp(54));primary.setTextSize(TypedValue.COMPLEX_UNIT_SP,16);add(card,primary,14);
  secondaryRow=row(card,8);search=button("Chercher la trottinette",SECONDARY,()->{showAll=false;search();});cell(secondaryRow,search);repair=button("Nouvel appairage",SECONDARY,()->last(true));cell(secondaryRow,repair);
  scanRow=new LinearLayout(this);scanRow.setGravity(Gravity.CENTER_VERTICAL);add(card,scanRow,14);
  ProgressBar spinner=new ProgressBar(this,null,android.R.attr.progressBarStyleSmall);spinner.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));scanRow.addView(spinner,new LinearLayout.LayoutParams(dp(20),dp(20)));
  scanLabel=text("Scanning for a nearby G3…",14,MUTED,null);scanLabel.setPadding(dp(10),0,0,0);scanRow.addView(scanLabel);
  devices=vertical();add(card,devices,4);
  showAllButton=button("Pas dans la liste ? Afficher tous les appareils",SECONDARY,()->{showAll=true;search();});showAllButton.setTextSize(TypedValue.COMPLEX_UNIT_SP,13.5f);showAllButton.setMinHeight(dp(40));add(card,showAllButton,8);
  hint(card,"Turn the scooter on and close the Segway app. For a new pairing, briefly press Power when asked.",12);
  keyButton=button("Show pairing key",SECONDARY,this::showPairingKey);keyButton.setTextSize(TypedValue.COMPLEX_UNIT_SP,13.5f);keyButton.setMinHeight(dp(40));add(card,keyButton,10);
 }

 // ── Einrichtung ──────────────────────────────────────────
 private void setupCard(LinearLayout column){
  LinearLayout body=collapsibleCard(column,"Setup","Permissions needed for scan & navigation","Bluetooth is needed to connect. Notification access is needed to read Google Maps directions. Battery optimization off keeps the connection alive.",false);
  LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
  setupSummary=text("",13,MUTED,medium());head.addView(setupSummary); body.addView(head);
  setupBody=vertical();add(body,setupBody,6);
  bluetoothStep=step(setupBody,"1","Bluetooth permission","To scan and connect to the scooter.","Allow",this::permissions);
  listenerStep=step(setupBody,"2","Notification access","To read Google Maps navigation instructions.","Open",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
  batteryStep=step(setupBody,"3","Disable battery optimization","Recommended so Android doesn't kill the connection.","Open",()->{try{startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(Exception e){notice("Setting unavailable.");}});
  hint(body,"Notification access blocked on Android 13+? In App info > NinePNJ, enable \"Allow restricted settings\".",10);
 }
 private Step step(LinearLayout parent,String number,String title,String sub,String action,Runnable run){
  Step s=new Step();s.number=number;LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(0,dp(10),0,dp(10));parent.addView(r);
  s.badge=text(number,13,ACCENT_STRONG,Typeface.DEFAULT_BOLD);s.badge.setGravity(Gravity.CENTER);r.addView(s.badge,new LinearLayout.LayoutParams(dp(30),dp(30)));
  LinearLayout texts=vertical();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(12);lp.rightMargin=dp(8);r.addView(texts,lp);
  s.title=text(title,15,TEXT,medium());texts.addView(s.title);s.sub=text(sub,12.5f,MUTED,null);texts.addView(s.sub);
  s.action=button(action,TONAL,run);s.action.setMinHeight(dp(38));s.action.setPadding(dp(14),dp(6),dp(14),dp(6));s.action.setTextSize(TypedValue.COMPLEX_UNIT_SP,13.5f);r.addView(s.action);
  return s;
 }
 private void stepState(Step s,boolean done){
  s.badge.setText(done?"✓":s.number);
  s.badge.setTextColor(done?ON_ACCENT:ACCENT_STRONG);s.badge.setBackground(oval(done?SUCCESS:ACCENT_SOFT));s.action.setVisibility(done?View.GONE:View.VISIBLE);
 }

 // ── Navigation ───────────────────────────────────────────
 private void navigationCard(LinearLayout column){
  LinearLayout card=card(column);
  LinearLayout trow=new LinearLayout(this); trow.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout tcol=vertical(); LinearLayout.LayoutParams tlp2=new LinearLayout.LayoutParams(0,-2,1); trow.addView(tcol,tlp2);
  tcol.addView(text("GPS navigation bridge",16,TEXT,Typeface.DEFAULT_BOLD)); tcol.addView(text("Google Maps → G3 screen",12.5f,MUTED,null));
  TextView h=helpButton("Sends Google Maps turn instructions to the scooter display. Start a route in Google Maps, keep this app connected, and enable auto mode."); trow.addView(h,new LinearLayout.LayoutParams(dp(32),dp(32))); card.addView(trow);
  maneuver=new LinearLayout(this);maneuver.setGravity(Gravity.CENTER_VERTICAL);maneuver.setPadding(dp(14),dp(14),dp(16),dp(14));add(card,maneuver,12);
  FrameLayout tile=new FrameLayout(this);tile.setBackground(shape(0x1F808080,16,0));maneuver.addView(tile,new LinearLayout.LayoutParams(dp(64),dp(64)));
  turn=new TurnIcon(this);FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.CENTER);tile.addView(turn,ip);
  LinearLayout texts=vertical();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(14);maneuver.addView(texts,lp);
  navMain=text("",21,TEXT,Typeface.DEFAULT_BOLD);texts.addView(navMain);navRoad=text("",15,TEXT,medium());texts.addView(navRoad);navMeta=text("",13,MUTED,null);texts.addView(navMeta);
  automatic=new Switch(this);automatic.setText("Start/stop G3 navigation automatically with Google Maps");automatic.setTextColor(TEXT);automatic.setTextSize(TypedValue.COMPLEX_UNIT_SP,15);automatic.setTypeface(medium());
  int[][] states={{android.R.attr.state_checked},{}};automatic.setThumbTintList(new ColorStateList(states,new int[]{ACCENT,night?0xFF93A2B2:0xFFFFFFFF}));automatic.setTrackTintList(new ColorStateList(states,new int[]{ACCENT,BORDER_STRONG}));
  automatic.setPadding(dp(14),dp(12),dp(10),dp(12));automatic.setBackground(shape(SURFACE2,14,BORDER));automatic.setSwitchPadding(dp(12));
  automatic.setChecked(ConnectService.armed);automatic.setOnCheckedChangeListener((v,checked)->ConnectService.arm(checked));add(card,automatic,12);
  LinearLayout r=row(card,12);
  cell(r,button("Open Google Maps",PRIMARY,()->{Intent i=getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");if(i==null)notice("Google Maps is not installed.");else startActivity(i);}));
  TextView stop=button("Stop",DANGER_BUTTON,()->{automatic.setChecked(false);ConnectService s=ConnectService.instance;if(s!=null)s.stopNavigation();});cell(r,stop);
  hint(card,"Connect before leaving and wait for the first arrow. \"Stop\" stops screen navigation and auto mode.",10);
  divider(card);TextView tools=text("Outils",14,MUTED,medium());add(card,tools,0);
  LinearLayout r2=row(card,10);TextView manual=button("Manual send…",SECONDARY,this::manualDialog);cell(r2,manual);
  TextView test=button("Screen test · 15 s",SECONDARY,()->{ConnectService s=ConnectService.instance;if(s==null||!ConnectService.connected)notice("Connect to the scooter first.");else{s.displayTest();notice("Screen test: left arrow, 100 m, 15 s.");}});cell(r2,test);
  needsConnection.add(manual);needsConnection.add(test);
  manualState=text("",13,MUTED,null);add(card,manualState,10);
  manualStop=button("Stop l'envoi manuel",DANGER_BUTTON,()->{ConnectService service=ConnectService.instance;if(service!=null)service.stopManual();});add(card,manualStop,8);
 }



 private void handlebarCard(LinearLayout column){
  LinearLayout card=collapsibleCard(column,"Handlebar button","Choose the physical button action","Sets what the scooter's handlebar button does (register 0x4A). Changes are written to the scooter while stopped. 'Custom sound' needs an uploaded sound.",false);
  add(card,text("Safe actions (recommended)",14,TEXT,medium()),10);
  add(card,text("Warnings (6) · Boost (7) · Regen (4) · Custom sound (8)",13,MUTED,null),4);
  add(card,text("Experimental features (firmware dependent)",14,TEXT,medium()),12);
  add(card,text("Hill Hold (2) · Parking mode (1) · Walk mode (3) · Single/dual motor (5). Test while stopped, in a safe place.",13,MUTED,null),4);
  Spinner action=spinner(labels(),7); add(card,action,10);
  LinearLayout r=row(card,10);
  TextView readBtn=button("Read",SECONDARY,()->soundJob(c->{int v=c.read(0x4a); keyRead=v; keyNote="Current: "+SoundFile.keyName(v);})); cell(r,readBtn);
  TextView applyBtn=button("Apply",PRIMARY,()->{int a=action.getSelectedItemPosition()+1; soundJob(c->{int old=c.customKey(a); if(old!=a) previousKey=old; keyNote="Current: "+SoundFile.keyName(a)+(old!=a?" · avant "+SoundFile.keyName(old):"");});}); cell(r,applyBtn);
  TextView restoreBtn=button("Restore defaults",DANGER_BUTTON,this::restoreSegwayDefaults); cell(r,restoreBtn);
  soundWrites.add(readBtn); soundWrites.add(applyBtn); soundWrites.add(restoreBtn);
  hint(card,"The change is written to the scooter (while stopped). Custom sound requires an uploaded sound (Sound Studio tab).",8);
 }
 // ── Ride ─────────────────────────────────────────────
 private TextView speedValue,batteryValue,tempValue,tripValue,rangeValue;
 private void telemetryCard(LinearLayout column){
  LinearLayout card=collapsibleCard(column,"Live ride","Battery, speed, temperature, trip","Shows values read from the scooter (VCU registers). Availability depends on model/firmware. This does not change any scooter setting.",false);
  LinearLayout grid=row(card,8);
  speedValue=metric(grid,"Speed","--"); batteryValue=metric(grid,"Battery","--");
  LinearLayout grid2=row(card,8);
  tempValue=metric(grid2,"Temperature","--"); tripValue=metric(grid2,"Trip","--");
  LinearLayout grid3=row(card,8); rangeValue=metric(grid3,"Range","--"); TextView spacer=text("",1,TEXT,null);cell(grid3,spacer);
  hint(card,"Indicative reading (VCU register). No speed/region/motor power changes — 100% homologation compliant.",8);
 }
 private TextView metric(LinearLayout row,String label,String value){
  LinearLayout box=vertical();box.setPadding(dp(10),dp(10),dp(10),dp(10));box.setBackground(shape(SURFACE2,8,BORDER));cell(row,box);
  box.addView(text(label,11,MUTED,medium()));
  TextView v=text(value,20,TEXT,Typeface.DEFAULT_BOLD);box.addView(v);return v;
 }
 // ── Settings ────────────────────────────────────────────
 private void settingsCard(LinearLayout column){
  LinearLayout card=collapsibleCard(column,"Scooter settings","Acceleration / range display","Reads and writes scooter settings while stopped. Each change is read back for confirmation. On some models (e.g. F3) writes are disabled.",false);
  add(card,text("Sport mode acceleration",14,TEXT,medium()),14);LinearLayout r=row(card,8);
  for(int i=1;i<=3;i++){final int level=i;levels[i-1]=button( "Niveau "+i,SECONDARY,()->setting( "Niveau "+level+" writing and reading back…",c->{c.acceleration(level);knownLevel=level;settingsNote= "Niveau "+level+" confirmed by the scooter.";}));cell(r,levels[i-1]);needsConnection.add(levels[i-1]);}
  add(card,text("Range display on screen",14,TEXT,medium()),16);LinearLayout r2=row(card,8);
  for(int i=0;i<2;i++){final boolean on=i==0;ranges[i]=button(on?"On":"Off",SECONDARY,()->setting( "Range display: "+(on?"on":"off")+"…",c->{c.range(on);knownRange=on?1:0;settingsNote= "Range display "+(on?"on":"off")+" · read-back confirmed.";}));cell(r2,ranges[i]);needsConnection.add(ranges[i]);}
  settingsInfo=text("",13.5f,MUTED,null);add(card,settingsInfo,14);
  TextView read=button("Read les valeurs",TONAL,this::readSettings);add(card,read,12);needsConnection.add(read);
  TextView restore=button("Restore Segway defaults (sons/bouton)",DANGER_BUTTON,this::restoreSegwayDefaults);add(card,restore,10);needsConnection.add(restore);
  hint(card,"Restore: resets sounds to default (register 0x1F) and button action to Parking (0x4A=1). Do while stopped.",6);
 }
 private void restoreSegwayDefaults(){
  ConnectService s=ConnectService.instance;if(s==null||!ConnectService.connected){notice("Connect to the scooter first.");return;}
  new AlertDialog.Builder(this).setTitle("Restore Segway defaults")
   .setMessage("Reset sounds to default and set button action to Parking? (while stopped)")
   .setPositiveButton("Restaurer",(d,w)->{settingsNote="Restauration in progress…";render();s.command(c->{
     try{c.customKey(1);}catch(Exception ignored){} // parking mode as safe default
     try{int v=c.read(0x1f); c.writeVerified(0x1f, v & ~0x7000);}catch(Exception ignored){}
     settingsNote="Restore requested (default sounds / Parking button).";
   });})
   .setNegativeButton("Cancel",null).show();
 }
 private void readSettings(){ConnectService s=ConnectService.instance;if(s==null||!ConnectService.connected){notice("Connect to the scooter first.");return;}settingsNote="Reading values…";render();s.command(readJob());}
 private static ConnectService.Job readJob(){return c->{try{int level=c.read(0x6e);boolean range=(c.read(0x2f)&0x10)!=0;knownLevel=level;knownRange=range?1:0;settingsNote="";ConnectService.log( "Acceleration: "+level+ " · Range display: "+(range?"on":"off"));}catch(Exception e){settingsNote= "Read failed: "+ConnectService.message(e);throw e;}};}
 private void setting(String pending,ConnectService.Job job){
  ConnectService s=ConnectService.instance;if(s==null||!ConnectService.connected){notice("Connect to the scooter first.");return;}
  settingsNote=pending;render();s.command(c->{try{job.run(c);}catch(Exception e){settingsNote= "Not applied: "+ConnectService.message(e);throw e;}});
 }

 // ── Eigene Sounds ────────────────────────────────────────
 private static final int PICK_AUDIO=7;
 private TextView soundSource,soundInfo,soundStatus,uploadButton,cancelButton,keyState,bitsState,scanButton,scanCurrent,hitsText;
 private Spinner soundTarget,keyAction;private LinearLayout slotRow;private EditText slotField,maskField,startField,lengthField,scanFrom,scanTo,scanPause;private CheckBox normalize;
 private final List<View> soundWrites=new ArrayList<>();private AudioDecoder.Pcm decoded;private boolean toneSelected;private AudioTrack preview;
 private boolean scanRunning;private int scanValue,lastPlayed=-1;private final TreeSet<Integer> hits=new TreeSet<>();
 private final Runnable scanStep=new Runnable(){public void run(){if(!scanRunning)return;int[] r=scanRange();if(scanValue>r[1]){scanRunning=false;notice("Playback finished."+(hits.isEmpty()?"": " Sound heard on: "+join(hits)+"."));renderSound();return;}playNumber(scanValue++);handler.postDelayed(this,Math.round(1000*Math.max(1f,number(scanPause,60,3))));}};
 private void soundCard(LinearLayout column){
  LinearLayout card=card(column);title(card,"Sounds & volume","Upload, volume, reset · while stopped only");
  add(card,text("Volume",14,TEXT,medium()),14);
  LinearLayout volRow=row(card,10);
  TextView volRead=button("Read volume",SECONDARY,()->soundJob(c->{int v=c.readVolume();soundNote="Volume: "+v+"%";}));
  TextView volDown=button("−10%",SECONDARY,()->soundJob(c->{int v=Math.max(0,c.readVolume()-10);c.writeVolume(v);soundNote="Volume: "+v+"%";}));
  TextView volUp=button("+10%",SECONDARY,()->soundJob(c->{int v=Math.min(100,c.readVolume()+10);c.writeVolume(v);soundNote="Volume: "+v+"%";}));
  cell(volRow,volRead);cell(volRow,volDown);cell(volRow,volUp);
  soundWrites.add(volRead);soundWrites.add(volDown);soundWrites.add(volUp);
  divider(card);
  LinearLayout r=row(card,14);cell(r,button("Choose audio file",TONAL,()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");try{startActivityForResult(i,PICK_AUDIO);}catch(Exception e){notice("File picker unavailable.");}}));
  cell(r,button("Test sound (3 beeps)",SECONDARY,()->{toneSelected=true;decoded=null;soundSource.setText("Test sound: three rising beeps, 1.5 s");renderSound();}));
  soundSource=text("No file selected.",13.5f,MUTED,null);add(card,soundSource,10);
  LinearLayout times=row(card,4);startField=field(times,"Start (s)","0");lengthField=field(times,"Duration (s, max 4)","4");
  normalize=new CheckBox(this);normalize.setText("Normalize volume");normalize.setTextColor(TEXT);normalize.setButtonTintList(ColorStateList.valueOf(ACCENT));normalize.setChecked(true);add(card,normalize,6);
  fieldLabel(card,"Sound for");soundTarget=spinner(new String[]{"Custom button (slot 71)","Alarm (slot 72)","Startup (slot 73)","Other slot"},0);add(card,soundTarget,2);
  slotRow=row(card,4);slotField=field(slotRow,"Slot (0–255)","");maskField=field(slotRow,"Bit in 0x1F (optional)","");
  soundInfo=text("",12.5f,MUTED,null);add(card,soundInfo,8);
  LinearLayout actions=row(card,12);cell(actions,button("Preview",SECONDARY,this::previewSound));uploadButton=button("Upload",PRIMARY,this::uploadSound);cell(actions,uploadButton);soundWrites.add(uploadButton);
  cancelButton=button("Cancel l'envoi",DANGER_BUTTON,()->soundCancel=true);add(card,cancelButton,8);
  soundStatus=text("",13.5f,TEXT,medium());add(card,soundStatus,10);
  divider(card);add(card,text("Custom sound ou d'origine",14,MUTED,medium()),0);
  hint(card,"One bit per event in register 0x1F. Upload enables it automatically; here you can toggle it for the selected event.",6);
  LinearLayout bits=row(card,10);TextView bitsRead=button("Read",SECONDARY,()->soundJob(c->{int v=c.read(0x1f);bitsNote=bitsText(v);}));cell(bits,bitsRead);
  TextView own=button("Custom sound",SECONDARY,()->toggleBits(true)),factory=button("Default sound",SECONDARY,()->toggleBits(false));cell(bits,own);cell(bits,factory);soundWrites.add(bitsRead);soundWrites.add(own);soundWrites.add(factory);
  bitsState=text("",13,MUTED,null);add(card,bitsState,8);
  divider(card);add(card,text("Action du bouton custom",14,MUTED,medium()),0);
  keyAction=spinner(labels(),7);add(card,keyAction,8);
  LinearLayout keys=row(card,10);TextView keyReadButton=button("Read",SECONDARY,()->soundJob(c->{int v=c.read(0x4a);keyRead=v;keyNote= "Current: "+SoundFile.keyName(v);}));cell(keys,keyReadButton);
  TextView keyWrite=button("Write",PRIMARY,()->{int action=keyAction.getSelectedItemPosition()+1;soundJob(c->{int old=c.customKey(action);if(old!=action)previousKey=old;keyNote= "Current: "+SoundFile.keyName(action)+(old!=action?" · before "+SoundFile.keyName(old):"");});});cell(keys,keyWrite);
  TextView keyBack=button("Retour",SECONDARY,()->{int old=previousKey;if(old<1){notice("No previous action saved.");return;}soundJob(c->{c.customKey(old);previousKey=-1;keyRead=old;keyNote= "Restored to "+SoundFile.keyName(old);});});cell(keys,keyBack);
  soundWrites.add(keyReadButton);soundWrites.add(keyWrite);soundWrites.add(keyBack);
  keyState=text("",13,MUTED,null);add(card,keyState,8);
  divider(card);add(card,text("Read tous les sons",14,MUTED,medium()),0);
  hint(card,"Plays numbers one by one (register 0x77). No upload.",6);
  LinearLayout range=row(card,4);scanFrom=field(range,"From","0");scanTo=field(range,"To","255");scanPause=field(range,"Pause (s)","3");
  scanCurrent=text("—",34,ACCENT_STRONG,Typeface.DEFAULT_BOLD);scanCurrent.setGravity(Gravity.CENTER);scanCurrent.setPadding(0,dp(8),0,dp(8));scanCurrent.setBackground(shape(SURFACE2,14,BORDER));add(card,scanCurrent,10);
  LinearLayout scan=row(card,10);TextView prev=button("◀",SECONDARY,()->step(-1));cell(scan,prev);
  scanButton=button("Start",PRIMARY,()->{if(scanRunning){scanRunning=false;handler.removeCallbacks(scanStep);}else{scanRunning=true;scanValue=scanRange()[0];handler.post(scanStep);}renderSound();});cell(scan,scanButton);
  TextView next=button("▶",SECONDARY,()->step(1));cell(scan,next);soundWrites.add(prev);soundWrites.add(scanButton);soundWrites.add(next);
  TextView hit=button("Sound heard here",TONAL,()->{if(lastPlayed<0)return;hits.add(lastPlayed);ConnectService.log( "Sound playback: heard at number "+lastPlayed+". ");renderSound();});add(card,hit,8);
  hitsText=text("",13,MUTED,null);add(card,hitsText,8);
  soundTarget.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> a,View v,int i,long id){renderSound();}public void onNothingSelected(AdapterView<?> a){}});
  for(EditText e:new EditText[]{slotField,maskField})e.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence c,int a,int b,int d){}public void onTextChanged(CharSequence c,int a,int b,int d){}public void afterTextChanged(android.text.Editable x){renderSound();}});
 }
 @Override protected void onActivityResult(int code,int result,Intent data){
  super.onActivityResult(code,result,data);if(code!=PICK_AUDIO||result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();
  soundSource.setText("Lecture du fichier…");
  new Thread(()->{try{AudioDecoder.Pcm pcm=AudioDecoder.decode(this,uri);runOnUiThread(()->{decoded=pcm;toneSelected=false;soundSource.setText(String.format(Locale.US,"File loaded · %.1f s · %d Hz",pcm.seconds(),pcm.rate));renderSound();});}
   catch(Exception e){runOnUiThread(()->{decoded=null;soundSource.setText(  "Unreadable file: "+ConnectService.message(e));renderSound();});}}).start();
 }
 /** Selected target: slot and 0x1F mask; slot -1 = invalid input, mask -1 = invalid bit. */
 private int targetSlot(){int i=soundTarget.getSelectedItemPosition();if(i<3)return SoundFile.SLOTS[i];try{int n=Integer.parseInt(slotField.getText().toString().trim());return n>=0&&n<=255?n:-1;}catch(NumberFormatException e){return -1;}}
 private int targetMask(){int i=soundTarget.getSelectedItemPosition();if(i<3)return SoundFile.MASKS[i];String t=maskField.getText().toString().trim().toLowerCase(Locale.ROOT);if(t.isEmpty())return 0;
  try{int n=t.startsWith("0x")?Integer.parseInt(t.substring(2),16):Integer.parseInt(t);return n>0&&n<=0x8000&&(n&(n-1))==0?n:-1;}catch(NumberFormatException e){return -1;}}
 private float[] samples(){
  if(toneSelected)return SoundFile.testTone();if(decoded==null)throw new IllegalStateException("Choose an audio file or the test sound first.");
  return SoundFile.prepare(decoded.mono,decoded.rate,number(startField,3600,0),Math.max(0.2f,number(lengthField,SoundFile.MAX_SECONDS,SoundFile.MAX_SECONDS)),normalize.isChecked());
 }
 private void previewSound(){try{float[] s=samples();if(preview!=null)preview.release();preview=AudioDecoder.play(s);}catch(Exception e){notice(ConnectService.message(e));}}
 private void uploadSound(){
  int slot=targetSlot(),mask=targetMask(),event=soundTarget.getSelectedItemPosition();
  if(slot<0||mask<0){notice(slot<0?"Enter a slot number 0–255.":"Bit in 0x1F: a single bit, e.g. 0x8000, or leave empty.");return;}
  final byte[] payload;try{payload=SoundFile.payload(SoundFile.wav(samples()));}catch(Exception e){notice(ConnectService.message(e));return;}
  Runnable start=()->{soundCancel=false;soundDone=0;soundTotal=SoundFile.chunks(payload.length);soundNote="Uploading to slot "+slot+" in progress…";soundJob(c->{
    try{c.uploadSound(slot,payload,mask,(d,t)->{soundDone=d;soundTotal=t;},()->soundCancel);String extra=event==1?" Test: trigger the alarm on the scooter.":event==2?" Test: turn the scooter off and on.":"";
     // The button only plays the sound if its action is "custom sound"; otherwise it keeps e.g. the hazard lights.
     if(event==0){int old=c.customKey(SoundFile.KEY_SOUND);if(old!=SoundFile.KEY_SOUND){previousKey=old;extra= " Custom button changed from "+SoundFile.keyName(old)+" to sound effect.";}keyRead=SoundFile.KEY_SOUND;keyNote= "Current: "+SoundFile.keyName(SoundFile.KEY_SOUND);extra+=" Test: press the custom button.";}
     soundNote="Upload finished, checksum confirmed by the scooter"+(mask!=0?", custom sound active.":".")+extra;
    }catch(Exception e){soundNote= "Upload failed: "+ConnectService.message(e);throw e;}});};
  // Slot 71 is confirmed by the capture, 73 by a test on the scooter; others need an explicit confirmation.
  if(slot==71||slot==73){start.run();return;}
  AlertDialog d=new AlertDialog.Builder(this).setTitle("Slot "+slot+" not confirmed").setMessage("No upload to this slot has been observed on the scooter yet. An unknown slot may be rejected or overwrite an existing sound."+(mask==0?" Register 0x1F will not be changed.":"")).setPositiveButton("Upload anyway",(x,y)->start.run()).setNegativeButton("Cancel",null).show();
  d.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ACCENT);d.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ACCENT);
 }
 private void toggleBits(boolean custom){int mask=targetMask();if(mask<=0){notice("Aucun bit 0x1F connu pour cette cible.");return;}soundJob(c->{int v=c.soundBits(mask,custom);bitsNote=bitsText(v);});}
 private static String bitsText(int v){StringBuilder b=new StringBuilder(String.format(Locale.ROOT,"Register 0x1F = 0x%04x",v));for(int i=0;i<3;i++)b.append(" · ").append(SoundFile.EVENTS[i]).append((v&SoundFile.MASKS[i])!=0?": custom sound":": default sound");return b.toString();}
 private void soundJob(ConnectService.Job job){
  ConnectService s=ConnectService.instance;if(s==null||!ConnectService.connected){notice("Connect to the scooter first.");return;}if(soundBusy){notice("A sound command is already running.");return;}
  soundBusy=true;renderSound();s.command(c->{try{job.run(c);}catch(Exception e){if(soundNote.endsWith("in progress…")||soundNote.endsWith("in progress"))soundNote="Failed: "+ConnectService.message(e);throw e;}finally{soundBusy=false;}});
 }
 private void playNumber(int n){lastPlayed=n;scanCurrent.setText(String.valueOf(n));ConnectService s=ConnectService.instance;if(s==null||!ConnectService.connected){scanRunning=false;notice("Connect to the scooter first.");renderSound();return;}s.command(c->{c.playSound(n);ConnectService.log( "Lecture son : playSound "+n+".");});}
 private void step(int delta){if(scanRunning){scanRunning=false;handler.removeCallbacks(scanStep);}int[] r=scanRange();playNumber(Math.min(r[1],Math.max(r[0],lastPlayed<0?r[0]:lastPlayed+delta)));renderSound();}
 private int[] scanRange(){int a=Math.round(number(scanFrom,255,0)),b=Math.round(number(scanTo,255,255));return a<=b?new int[]{a,b}:new int[]{b,a};}
 private static float number(EditText e,float max,float fallback){try{float v=Float.parseFloat(e.getText().toString().trim().replace(',','.'));return v>=0&&v<=max?v:fallback;}catch(NumberFormatException x){return fallback;}}
 private static String join(Collection<Integer> values){StringBuilder b=new StringBuilder();for(int v:values){if(b.length()>0)b.append(", ");b.append(v);}return b.toString();}
 private static String[] labels(){String[] l=new String[8];for(int i=0;i<8;i++)l[i]=SoundFile.keyName(i+1);return l;}
 private void renderSound(){
  boolean connected=ConnectService.connected,ready=connected&&writable()&&!soundBusy;
  for(View v:soundWrites)enable(v,ready||v==scanButton&&scanRunning);enable(uploadButton,ready&&!scanRunning&&(toneSelected||decoded!=null));
  cancelButton.setVisibility(soundBusy&&soundNote.endsWith("en cours…")?View.VISIBLE:View.GONE);
  int i=soundTarget.getSelectedItemPosition(),slot=targetSlot(),mask=targetMask();slotRow.setVisibility(i==3?View.VISIBLE:View.GONE);
  soundInfo.setText(i<3?String.format(Locale.ROOT,"Slot %d · Bit 0x%04x in Register 0x1F · %s",slot,mask,i==0?"confirmed on scooter; sets custom button to sound effect":i==2?"confirmed on scooter":"reported by Segway server, not tested yet")
   :slot<0?"Enter a slot number 0–255.":mask<0?"Bit in 0x1F: a single bit, e.g. 0x8000, or leave empty.":"Slot "+slot+(mask==0?" · Register 0x1F stays unchanged.":String.format(Locale.ROOT," · Bit 0x%04x will be cleared then set.",mask))+" Unknown slots may be rejected or overwrite a sound.");
  String progress=soundBusy&&soundNote.endsWith("en cours…")?" "+soundDone+"/"+soundTotal+" paquets":"";
  soundStatus.setText(!connected?"Connect the scooter to manage sounds.":!writable()?"Available on MAX G3 only.":soundNote+progress);
  int read=keyRead;if(read>=1&&read<=8){keyRead=-1;if(keyAction.getSelectedItemPosition()!=read-1)keyAction.setSelection(read-1);}
  keyState.setText(keyNote.isEmpty()?"Action pas encore lue.":keyNote);bitsState.setText(bitsNote.isEmpty()?"Pas encore lu.":bitsNote);
  scanButton.setText(scanRunning?"Stop":"Start");hitsText.setText(hits.isEmpty()?"No number marked.": "Sound heard on: "+join(hits));
 }
 private EditText field(LinearLayout row,String label,String value){LinearLayout box=vertical();cell(row,box);box.addView(text(label,12.5f,MUTED,medium()));EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);e.setSingleLine(true);e.setText(value);e.setContentDescription(label);e.setBackgroundTintList(ColorStateList.valueOf(ACCENT));box.addView(e);return e;}
 private Spinner spinner(String[] items,int selected){Spinner s=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,items);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setSelection(selected);return s;}

 // ── Protokoll ────────────────────────────────────────────
 private void logCard(LinearLayout column){
  LinearLayout card=card(column);LinearLayout head=row(card,0);head.setGravity(Gravity.CENTER_VERTICAL);
  head.addView(text("Log",18,TEXT,Typeface.DEFAULT_BOLD),new LinearLayout.LayoutParams(0,-2,1));
  TextView copy=button("Copy",TONAL,()->{clip("NinePNJ Log",ConnectService.logs());notice("Log copied.");});copy.setMinHeight(dp(36));copy.setPadding(dp(14),dp(4),dp(14),dp(4));copy.setTextSize(TypedValue.COMPLEX_UNIT_SP,13.5f);head.addView(copy);
  logView=text("",11.5f,LOG_TEXT,Typeface.MONOSPACE);logView.setTextIsSelectable(true);logView.setPadding(dp(12),dp(10),dp(12),dp(10));logView.setBackground(shape(LOG_BG,14,0));logView.setLineSpacing(0,1.2f);add(card,logView,12);
  LinearLayout r=row(card,10);logToggle=button("Show all",SECONDARY,()->{logExpanded=!logExpanded;shownLog="";render();});cell(r,logToggle);
  cell(r,button("Maps diagnostic",SECONDARY,()->{clip("Maps diagnostic NinePNJ",MapsState.diagnostic);notice("Maps diagnostic copied. Contains current Maps text and street names.");}));
  hint(card,"If arrows are missing, Maps diagnostic shows what Android provides. It contains Maps navigation text (including street names); other apps and Bluetooth keys are not captured.",10);
 }

 // ── Hinweise ─────────────────────────────────────────────
 private void infoCard(LinearLayout column){
  LinearLayout card=card(column);TextView head=text("Info & licenses  ▾",15,TEXT,medium());add(card,head,0);
  TextView body=text("If Google Maps does not provide total remaining distance, the app sends 1337 km as a placeholder. Next-turn distance and direction still come from Maps.\n\nClose other Bluetooth apps before connecting. If needed, exclude NinePNJ from battery optimization.\n\nGoogle Maps formats and arrow recognition can vary by version. Unrecognized instructions stop sending (no wrong arrow). G3 packets were confirmed on scooter; Bluetooth/Maps reading confirmed on Android 16; test new screen features on your scooter.\n\nOther apps' notifications are filtered before reading. Pairing keys stay in the app's private storage. No firmware updates. Model: OpenDash / KTM-Nav-GEN3 (MIT); TensorFlow Lite (Apache 2.0). Licenses in APK and source code.",13,MUTED,null);
  body.setVisibility(View.GONE);add(card,body,10);
  head.setOnClickListener(v->{boolean open=body.getVisibility()!=View.VISIBLE;body.setVisibility(open?View.VISIBLE:View.GONE);head.setText(open?"Info & licenses  ▴":"Info & licenses  ▾");});
 }

 // ── Zustand anzeigen (jede Sekunde) ──────────────────────
 private void render(){
  boolean connected=ConnectService.connected;ConnectService service=ConnectService.instance;String status=ConnectService.status;
  boolean justConnected=connected&&!wasConnected;if(connected!=wasConnected){knownLevel=0;knownRange=-1;settingsNote="";}
  wasConnected=connected;
  // Read the current values once per connection, like the web app does after connecting.
  if(justConnected){ConnectService s=ConnectService.instance;if(s!=null){settingsNote="Reading values…";s.command(readJob());}}
  int state=connected?(ConnectService.manualActive||status.startsWith("Navigation active on the G3")?NAVIGATING:CONNECTED):service!=null?(status.contains("Power button")?PAIRING:CONNECTING):status.startsWith("Connection failed")||status.startsWith("Stopped")?FAILED:OFFLINE;
  // Kopf-Chip
  String[] chipText={"Hors ligne","Connect…","Appairage","Connected",ConnectService.manualActive?"Manuel":"Navigation","Erreur"};
  int[] chipFg={MUTED,WARN,WARN,SUCCESS,ON_ACCENT,DANGER},chipBg={SURFACE2,WARN_SOFT,WARN_SOFT,SUCCESS_SOFT,ACCENT,DANGER_SOFT};
  chip.setText(chipText[state]);chip.setTextColor(chipFg[state]);chip.setBackground(shape(chipBg[state],99,state==OFFLINE?BORDER:0));
  GradientDrawable dot=oval(chipFg[state]);dot.setSize(dp(8),dp(8));chip.setCompoundDrawablesRelativeWithIntrinsicBounds(dot,null,null,null);
  // Statusfeld
  statusTitle.setText(state==PAIRING?"Briefly press the Power button":state==OFFLINE&&!status.startsWith("Not connected")?status:state==OFFLINE?"Not connected":status);
  statusDetail.setText(state==PAIRING?"The scooter is waiting for confirmation. Pairing will be saved after that.":state==OFFLINE?(hasLast()?"Last saved scooter.":"No saved scooter. Start a scan."):state==CONNECTING?"Connecting…":state==FAILED?"Scooter on? Segway app closed? Try again or re-pair.":ConnectService.manualActive?"Manual mode · Maps paused.":MapsState.status);
  int boxBg=state==CONNECTED||state==NAVIGATING?SUCCESS_SOFT:state==PAIRING||state==CONNECTING?WARN_SOFT:state==FAILED?DANGER_SOFT:SURFACE2;
  int boxLine=state==PAIRING?WARN:state==FAILED?DANGER:state==CONNECTED||state==NAVIGATING?0:BORDER;
  statusBox.setBackground(shape(boxBg,14,boxLine));statusTitle.setTextColor(state==PAIRING||state==CONNECTING?WARN:state==FAILED?DANGER:state==CONNECTED||state==NAVIGATING?SUCCESS:TEXT);
  statusTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP,state==PAIRING?18:15.5f);
  // Connectsknöpfe
  boolean online=service!=null;primaryMode=online?0:hasLast()?1:2;
  primary.setText(online?(connected?"Connect trennen":"Cancel"):hasLast()?"Reconnect last device":"Chercher la trottinette");style(primary,online?DANGER_BUTTON:PRIMARY);
  secondaryRow.setVisibility(!online&&hasLast()?View.VISIBLE:View.GONE);
  enable(search,!scanning);
  scanRow.setVisibility(scanning?View.VISIBLE:View.GONE);devices.setVisibility(online?View.GONE:View.VISIBLE);
  showAllButton.setVisibility(!online&&!showAll&&(scanning||searched)?View.VISIBLE:View.GONE);
  keyButton.setVisibility(storedKey()!=null?View.VISIBLE:View.GONE);
  // Einrichtung
  boolean bt=allowed(),listener=MapsState.listenerReady,battery=batteryUnrestricted();
  stepState(bluetoothStep,bt);stepState(listenerStep,listener);stepState(batteryStep,battery);
  int done=(bt?1:0)+(listener?1:0)+(battery?1:0);setupSummary.setText(bt&&listener?"Ready ✓":done+" of 3");setupSummary.setTextColor(bt&&listener?SUCCESS:MUTED);
  // Navigation
  if(automatic.isChecked()!=ConnectService.armed)automatic.setChecked(ConnectService.armed);
  MapsState.Sample sample=MapsState.current;boolean live=state==NAVIGATING||sample!=null&&connected&&ConnectService.armed;
  if(ConnectService.manualActive){turn.set(-1,ON_ACCENT);navMain.setText("Manual send");navRoad.setText(ConnectService.manualStatus);navMeta.setText("Google Maps en pause");}
  else if(sample!=null){turn.set(sample.icon,live?ON_ACCENT:ACCENT_STRONG);navMain.setText(distance(sample.step));navRoad.setText(sample.road==null||sample.road.isEmpty()?"Follow the road":sample.road);
   navMeta.setText((sample.distancePlaceholder?"Remaining distance unknowne":distance(sample.remaining)+" restante")+" · ca. "+Math.max(1,(sample.seconds+59)/60)+" min");}
  else{turn.set(-1,MUTED);navMain.setText(connected?"Waiting for Google Maps":"No navigation");navRoad.setText(ConnectService.armed?"Start a route in Google Maps.":"Maps auto off.");navMeta.setText(MapsState.status);}
  maneuver.setBackground(shape(live||ConnectService.manualActive?ACCENT:SURFACE2,18,live||ConnectService.manualActive?0:BORDER));
  int fg=live||ConnectService.manualActive?ON_ACCENT:TEXT;navMain.setTextColor(fg);navRoad.setTextColor(fg);navMeta.setTextColor(live||ConnectService.manualActive?ON_ACCENT:MUTED);navMeta.setAlpha(live?.85f:1f);
  manualState.setText(ConnectService.manualStatus);manualStop.setVisibility(ConnectService.manualActive?View.VISIBLE:View.GONE);
  // Settings
  for(View v:needsConnection)enable(v,connected);renderSound();
  for(View v:levels)enable(v,connected&&writable());for(View v:ranges)enable(v,connected&&writable());
  for(int i=0;i<3;i++)style(levels[i],knownLevel==i+1?SELECTED:SECONDARY);
  style(ranges[0],knownRange==1?SELECTED:SECONDARY);style(ranges[1],knownRange==0?SELECTED:SECONDARY);
  String known=(knownLevel>=1&&knownLevel<=3? "Current: level "+knownLevel:knownLevel!=0? "Unknown level value: "+knownLevel:"Level not read yet")+" · Range display "+(knownRange<0?"unknowne":knownRange==1?"on":"off");
  if(connected&&!writable())known+="\nRead-only: register mapping not confirmed for this model (e.g. F3), changes disabled.";
  settingsInfo.setText(!connected?"Connect to read and change values.":settingsNote.isEmpty()?known:settingsNote+"\n"+known);
  // Log
  String all=ConnectService.logs(),visible=all;
  if(!logExpanded){String[] lines=all.split("\n");int from=Math.max(0,lines.length-14);StringBuilder b=new StringBuilder();for(int i=from;i<lines.length;i++){if(b.length()>0)b.append('\n');b.append(lines[i]);}visible=b.toString();}
  if(!visible.equals(shownLog)){shownLog=visible;logView.setText(visible.isEmpty()?"No entries.":visible);}
  logToggle.setText(logExpanded?"Show less":"Show all");
 }
 private static String distance(int meters){return meters<1000?meters+" m":String.format(Locale.US,"%.1f km",meters/1000f);}
 private boolean hasLast(){SharedPreferences p=getSharedPreferences("g3",MODE_PRIVATE);return p.getString("device",null)!=null&&p.getString("name",null)!=null;}
 private boolean batteryUnrestricted(){try{return ((PowerManager)getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName());}catch(Exception e){return false;}}

 // ── Manuelles Senden ─────────────────────────────────────
 private void manualDialog(){
  LinearLayout form=new LinearLayout(this);form.setOrientation(1);int pad=dp(20);form.setPadding(pad,dp(8),pad,0);ScrollView scroll=new ScrollView(this);scroll.addView(form);
  android.content.SharedPreferences preferences=getSharedPreferences("g3",MODE_PRIVATE);
  fieldLabel(form,"Direction");Spinner direction=new Spinner(this);String[] names={"Straight","Left","Right","Slight left","Slight right","Sharp left","Sharp right","U-turn","Roundabout right","Roundabout left","Arrival"};int[] icons={9,2,3,4,5,6,7,8,11,12,15};ArrayAdapter<String> options=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);direction.setAdapter(options);direction.setSelection(Math.min(names.length-1,Math.max(0,preferences.getInt("manualDirection",1))));form.addView(direction);
  EditText road=manualField(form,"Street",preferences.getString("manualRoad","TEST STREET"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
  EditText step=manualField(form,"Distance to turn (m)",preferences.getString("manualStep","100"),InputType.TYPE_CLASS_NUMBER);
  EditText minutes=manualField(form,"Remaining time (minutes)",preferences.getString("manualMinutes","5"),InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
  EditText remaining=manualField(form,"Remaining distance (km)",preferences.getString("manualRemaining","1337"),InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
  EditText duration=manualField(form,"Send duration (seconds, 0 = until stop)",preferences.getString("manualDuration","0"),InputType.TYPE_CLASS_NUMBER);
  CheckBox countdown=new CheckBox(this);countdown.setText("Count down remaining time");countdown.setButtonTintList(ColorStateList.valueOf(ACCENT));countdown.setChecked(preferences.getBoolean("manualCountdown",false));add(form,countdown,10);
  hint(form,"Works without Google Maps or notification access. Continuous mode sends about once per second. These values temporarily override Maps navigation. After stopping, you can re-enable Maps auto.",8);
  TextView error=text("",13.5f,DANGER,medium());add(form,error,6);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Manual screen navigation").setView(scroll).setPositiveButton("Continuous",null).setNeutralButton("Once",null).setNegativeButton("Cancel",null).create();
  dialog.setOnShowListener(shown->{for(int which:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_NEGATIVE})dialog.getButton(which).setTextColor(ACCENT);
   for(int which:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEUTRAL}){final boolean repeat=which==AlertDialog.BUTTON_POSITIVE;dialog.getButton(which).setOnClickListener(v->{try{
    ConnectService service=ConnectService.instance;if(service==null||!ConnectService.connected)throw new IllegalArgumentException("Connect to the scooter first.");
    ManualSender.Config config=ManualSender.Config.parse(icons[direction.getSelectedItemPosition()],road.getText().toString(),step.getText().toString(),remaining.getText().toString(),minutes.getText().toString(),duration.getText().toString(),repeat,countdown.isChecked());
    preferences.edit().putInt("manualDirection",direction.getSelectedItemPosition()).putString("manualRoad",road.getText().toString()).putString("manualStep",step.getText().toString()).putString("manualMinutes",minutes.getText().toString()).putString("manualRemaining",remaining.getText().toString()).putString("manualDuration",duration.getText().toString()).putBoolean("manualCountdown",countdown.isChecked()).apply();
    service.startManual(config);automatic.setChecked(false);dialog.dismiss();
   }catch(Exception e){error.setText(ConnectService.message(e));}});}});dialog.show();
 }
 private void fieldLabel(LinearLayout parent,String label){add(parent,text(label,13,MUTED,medium()),12);}
 private EditText manualField(LinearLayout parent,String label,String value,int type){fieldLabel(parent,label);EditText edit=new EditText(this);edit.setInputType(type);edit.setSingleLine(true);edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});edit.setText(value);edit.setContentDescription(label);edit.setBackgroundTintList(ColorStateList.valueOf(ACCENT));parent.addView(edit);return edit;}

 // ── Pairing key ─────────────────────────────────────
 /** The key this app created at the Power-button pairing; never read from the scooter. Same format as the web app. */
 private String storedKey(){SharedPreferences p=getSharedPreferences("g3",MODE_PRIVATE);String a=p.getString("device",null),k=a==null?null:p.getString("pair:"+a,null);if(k==null)return null;try{return NinebotCrypto.hex(android.util.Base64.decode(k,android.util.Base64.NO_WRAP));}catch(Exception e){return null;}}
 private void showPairingKey(){
  String key=storedKey();if(key==null){notice("No key saved for the last scooter.");return;}
  LinearLayout box=vertical();int pad=dp(20);box.setPadding(pad,dp(8),pad,0);
  box.addView(text("Scooter: "+getSharedPreferences("g3",MODE_PRIVATE).getString("name","?"),13.5f,MUTED,null));
  TextView value=text(key,17,TEXT,Typeface.MONOSPACE);value.setTextIsSelectable(true);value.setPadding(dp(12),dp(10),dp(12),dp(10));value.setBackground(shape(SURFACE2,12,BORDER));add(box,value,10);
  TextView warn=text("Anyone with this key can connect to your scooter and change settings. Do not share it. You can use it in the g3-connect web app (connection settings).",12.5f,WARN,null);add(box,warn,10);
  AlertDialog d=new AlertDialog.Builder(this).setTitle("Pairing key").setView(box).setPositiveButton("Copy",(x,y)->{
    ClipData clip=ClipData.newPlainText("Pairing key",key);
    // Android 13+ hides sensitive clips in the clipboard preview.
    if(Build.VERSION.SDK_INT>=33){PersistableBundle extras=new PersistableBundle();extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);clip.getDescription().setExtras(extras);}
    ((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(clip);Toast.makeText(this,"Key copied.",Toast.LENGTH_SHORT).show();
   }).setNegativeButton("Fermer",null).show();
  d.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ACCENT);d.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ACCENT);
 }

 // ── Bluetooth (Verhalten unverändert) ────────────────────
 private void disconnect(){ConnectService s=ConnectService.instance;if(s!=null)s.disconnect();}
 private void permissions(){List<String> names=new ArrayList<>();if(Build.VERSION.SDK_INT>=31){names.add(Manifest.permission.BLUETOOTH_SCAN);names.add(Manifest.permission.BLUETOOTH_CONNECT);}else names.add(Manifest.permission.ACCESS_FINE_LOCATION);if(Build.VERSION.SDK_INT>=33)names.add(Manifest.permission.POST_NOTIFICATIONS);requestPermissions(names.toArray(new String[0]),1);}
 @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){render();}
 private boolean allowed(){return Build.VERSION.SDK_INT>=31?checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED:checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
 private void search(){if(!allowed()){permissions();notice("Allow the permission then scan again.");return;}stopScan();try{BluetoothAdapter a=((BluetoothManager)getSystemService(BLUETOOTH_SERVICE)).getAdapter();if(a==null||!a.isEnabled()){notice("Turn Bluetooth on.");return;}scanner=a.getBluetoothLeScanner();devices.removeAllViews();seen.clear();scanning=true;searched=true;render();
   // No filter: some G3 advertisements omit service UUIDs. Only recognizable Ninebot devices enter the list.
   scanner.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scan);handler.postDelayed(()->{stopScan();render();if(seen.isEmpty())notice(showAll?"No named device found. Turn the scooter on; on Android 8–11 also enable location.":"No scooter found. Turn the scooter on; on Android 8–11 also enable location. Otherwise tap “Show all BLE devices”.");},10000);
  }catch(Exception e){scanning=false;notice(ConnectService.message(e));}}
 private void found(ScanResult r){if(!scanning||r.getScanRecord()==null)return;String name=r.getScanRecord().getDeviceName();if(name==null)name=r.getDevice().getName();if(name==null||name.trim().isEmpty())return;List<android.os.ParcelUuid> services=r.getScanRecord().getServiceUuids();boolean ninebot=services!=null&&(services.contains(NORDIC)||services.contains(NINEBOT));
  // G3 serials start with 1C; other Ninebot models with the same display (F3 Pro D / F3 D) are recognized by their BLE service.
  if(!isG3(name)&&!ninebot&&!showAll)return;String address=r.getDevice().getAddress();if(!seen.add(address))return;final String fullName=name;deviceRow(seen.size(),fullName,ninebot,r.getRssi(),()->connect(address,fullName,false));}
 private void deviceRow(int number,String name,boolean ninebot,int rssi,Runnable action){
  LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(14),dp(12),dp(14),dp(12));item.setBackground(pressable(SURFACE2,14,BORDER,TEXT));item.setClickable(true);item.setOnClickListener(v->action.run());
  TextView icon=text(isG3(name)?"G3":ninebot?"NB":"?",12,ACCENT_STRONG,Typeface.DEFAULT_BOLD);icon.setGravity(Gravity.CENTER);icon.setBackground(oval(ACCENT_SOFT));item.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));
  LinearLayout texts=vertical();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(12);item.addView(texts,lp);
  texts.addView(text(isG3(name)? "Ninebot MAX G3 · appareil "+number:ninebot? "Trottinette Ninebot (ex. F3) · "+name:name,15,TEXT,medium()));texts.addView(text((rssi>=-65?"Signal fort":rssi>=-80?"Signal moyen":"Signal faible")+" · "+rssi+" dBm",12.5f,MUTED,null));
  item.addView(text("Connect",14,ACCENT_STRONG,medium()));add(devices,item,8);
 }
 private void last(boolean force){String a=getSharedPreferences("g3",MODE_PRIVATE).getString("device",null),n=getSharedPreferences("g3",MODE_PRIVATE).getString("name",null);if(a==null||n==null){notice("Search and select a scooter first.");return;}connect(a,n,force);}
 private void connect(String address,String name,boolean force){if(!allowed()){permissions();return;}stopScan();if(ConnectService.instance!=null){notice("Disconnect first before trying again.");return;}Intent i=new Intent(this,ConnectService.class).setAction("connect").putExtra("address",address).putExtra("name",name).putExtra("force",force);try{startForegroundService(i);}catch(Exception e){notice(ConnectService.message(e));}handler.postDelayed(this::render,150);}
 private void stopScan(){if(scanner!=null&&scanning)try{scanner.stopScan(scan);}catch(Exception ignored){}scanning=false;}
 private void notice(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();ConnectService.log(text);}
 private void clip(String label,String value){((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(label,value));}
 @Override public void onResume(){super.onResume();handler.removeCallbacks(refresh);handler.post(refresh);}
 @Override public void onPause(){stopScan();handler.removeCallbacks(refresh);if(scanRunning){scanRunning=false;handler.removeCallbacks(scanStep);}super.onPause();}
 @Override public void onDestroy(){if(preview!=null)preview.release();super.onDestroy();}

 // ── Composants ──────────────────────────────────────────
 private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
 private static Typeface medium(){return Typeface.create("sans-serif-medium",Typeface.NORMAL);}
 private GradientDrawable shape(int fill,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
 private GradientDrawable oval(int fill){GradientDrawable g=new GradientDrawable();g.setShape(GradientDrawable.OVAL);g.setColor(fill);return g;}
 private Drawable pressable(int fill,int radius,int stroke,int ink){return new RippleDrawable(ColorStateList.valueOf((ink&0xFFFFFF)|0x33000000),shape(fill,radius,stroke),shape(Color.WHITE,radius,0));}
 private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 private TextView text(String value,float sp,int color,Typeface face){TextView t=new TextView(this);t.setText(value);t.setTextSize(TypedValue.COMPLEX_UNIT_SP,sp);t.setTextColor(color);if(face!=null)t.setTypeface(face);t.setLineSpacing(0,1.12f);return t;}
 private void hint(LinearLayout parent,String value,int top){add(parent,text(value,12.5f,MUTED,null),top);}
 private void add(LinearLayout parent,View v,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);parent.addView(v,lp);}
 private LinearLayout row(LinearLayout parent,int top){LinearLayout r=new LinearLayout(this);add(parent,r,top);return r;}
 private void cell(LinearLayout row,View v){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(row.getChildCount()>0)lp.leftMargin=dp(8);row.addView(v,lp);}
 private void divider(LinearLayout parent){View d=new View(this);d.setBackgroundColor(BORDER);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.topMargin=dp(16);lp.bottomMargin=dp(14);parent.addView(d,lp);}
 private LinearLayout card(LinearLayout column){LinearLayout c=vertical();c.setPadding(dp(16),dp(16),dp(16),dp(16));c.setBackground(shape(SURFACE,12,BORDER));c.setElevation(0);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(10);column.addView(c,lp);return c;}
 private void title(LinearLayout card,String title,String sub){card.addView(text(title,16,TEXT,Typeface.DEFAULT_BOLD));if(sub!=null)add(card,text(sub,12.5f,MUTED,null),2);}
 private LinearLayout collapsibleCard(LinearLayout column,String titleStr,String sub,String helpText,boolean openByDefault){
  LinearLayout c=card(column);
  LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);head.setClickable(true);head.setFocusable(true);
  LinearLayout texts=vertical();LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(0,-2,1);head.addView(texts,tlp);
  texts.addView(text(titleStr,16,TEXT,Typeface.DEFAULT_BOLD)); if(sub!=null) texts.addView(text(sub,12.5f,MUTED,null));
  if(helpText!=null){ TextView h=helpButton(helpText); LinearLayout.LayoutParams hlp=new LinearLayout.LayoutParams(dp(32),dp(32)); hlp.leftMargin=dp(8); head.addView(h,hlp); }
  TextView chev=text(openByDefault?"▲":"▼",12,MUTED,medium()); LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(-2,-2); clp.leftMargin=dp(8); head.addView(chev,clp);
  c.addView(head);
  LinearLayout body=vertical(); body.setVisibility(openByDefault?View.VISIBLE:View.GONE); c.addView(body);
  head.setOnClickListener(v->{boolean open=body.getVisibility()!=View.VISIBLE; body.setVisibility(open?View.VISIBLE:View.GONE); chev.setText(open?"▲":"▼");});
  return body;
 }
 private TextView helpButton(String message){
  TextView b=text("?",13,MUTED,Typeface.DEFAULT_BOLD); b.setGravity(Gravity.CENTER); b.setMinHeight(dp(32)); b.setMinWidth(dp(32));
  b.setBackground(shape(SURFACE2,16,BORDER)); b.setClickable(true); b.setFocusable(true);
  b.setOnClickListener(v->new AlertDialog.Builder(this).setMessage(message).setPositiveButton("OK",null).show());
  return b;
 }
 private TextView button(String label,int style,Runnable action){TextView b=text(label,14,TEXT,medium());b.setGravity(Gravity.CENTER);b.setMinHeight(dp(44));b.setPadding(dp(12),dp(9),dp(12),dp(9));b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->action.run());style(b,style);return b;}
 private void style(TextView b,int style){
  Integer current=(Integer)b.getTag();if(current!=null&&current==style)return;b.setTag(style);
  int fill,fg,line=0;
  switch(style){case PRIMARY:fill=ACCENT;fg=ON_ACCENT;break;case DANGER_BUTTON:fill=SURFACE;fg=DANGER;line=DANGER;break;case TONAL:fill=SURFACE2;fg=TEXT;line=BORDER;break;case SELECTED:fill=ACCENT_SOFT;fg=TEXT;line=BORDER_STRONG;break;default:fill=SURFACE;fg=TEXT;line=BORDER;}
  b.setTextColor(fg);b.setBackground(pressable(fill,8,line,fg));
 }
 private void enable(View v,boolean on){v.setEnabled(on);v.setAlpha(on?1f:.4f);}
}
