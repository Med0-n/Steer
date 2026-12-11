package ch.scootnav.bridge;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.util.Base64;
import java.util.concurrent.*;
import java.text.SimpleDateFormat;
import java.util.*;
/** User-started connected-device foreground service; stays active while Maps is in front. */
public final class ConnectService extends Service {
 static volatile ConnectService instance;static volatile String status="Non connecté.";static volatile boolean connected,armed=true,manualActive,autoReconnect=true;static volatile String manualStatus="Envoi manuel inactif.",deviceName=""; static volatile String lastAddress="",lastName=""; static volatile NinebotClient.Telemetry telemetry=null; private long nextTelemetryAt=0;
 private static final StringBuilder LOG=new StringBuilder();
 static synchronized void log(String value){String clean=value.replaceAll("(?i)[0-9a-f]{32,}","[supprimé]");LOG.append(new SimpleDateFormat("HH:mm:ss.SSS",Locale.ROOT).format(new Date())).append(" ").append(clean).append('\n');if(LOG.length()>28000)LOG.delete(0,LOG.indexOf("\n",LOG.length()-24000)+1);}
 static synchronized String logs(){return LOG.toString();}
 static void arm(boolean value){if(armed==value)return;armed=value;log("Automatique Maps "+(value?"activé":"désactivé"));ConnectService current=instance;if(value&&current!=null)current.useMaps();}
 private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();private final Handler main=new Handler(Looper.getMainLooper());
 private volatile BleWire wire;private volatile NinebotClient client;private NavigationLoop navigation;private final ManualSender manual=new ManualSender();private volatile boolean closing;private boolean connecting;private long testUntil,wakeRenewAt;private String lastMapsStatus="";
 private PowerManager.WakeLock wake;
 @Override public void onCreate(){super.onCreate();instance=this;NotificationManager manager=getSystemService(NotificationManager.class);manager.createNotificationChannel(new NotificationChannel("ninepnjion","G3-Connexion",NotificationManager.IMPORTANCE_LOW));
  PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  Intent quit=new Intent(this,ConnectService.class).setAction("disconnect");PendingIntent stop=PendingIntent.getService(this,1,quit,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  Notification note=new Notification.Builder(this,"ninepnjion").setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setContentTitle("NinePNJ").setContentText("Bluetooth actif · les instructions Maps restent locales").setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Déconnecter",stop).build()).build();
  if(Build.VERSION.SDK_INT>=29)startForeground(11,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);else startForeground(11,note);
  wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"g3connect:navigation");wake.setReferenceCounted(false);
  worker.scheduleWithFixedDelay(()->tick(),1000,1000,TimeUnit.MILLISECONDS);
 }
 @Override public int onStartCommand(Intent intent,int flags,int id){if(intent==null){stopSelf();return START_NOT_STICKY;}String action=intent.getAction();if("disconnect".equals(action)){disconnect();return START_NOT_STICKY;}if("connect".equals(action)&&!connecting&&!connected&&!closing){connecting=true;String address=intent.getStringExtra("address"),name=intent.getStringExtra("name");boolean force=intent.getBooleanExtra("force",false);worker.execute(()->connect(address,name,force));}return START_NOT_STICKY;}
 private void connect(String address,String name,boolean force){deviceName=name==null?"":name;lastAddress=address==null?"":address;lastName=deviceName;try{
   getSharedPreferences("g3",MODE_PRIVATE).edit().putString("device",address).putString("name",name).apply();String stored=getSharedPreferences("g3",MODE_PRIVATE).getString("pair:"+address,null);byte[] key=force||stored==null?null:Base64.decode(stored,Base64.NO_WRAP);
   try{open(address,name,key);}catch(Exception first){if(key==null||closing)throw first;log("L'appairage enregistré a échoué. Nouvelle session GATT pour appairage par bouton Power.");if(wire!=null)wire.close();open(address,name,null);}
   if(closing)return;connected=true;status="Connecté · Automatique Maps "+(armed?"prêt":"désactivé");log(status);
   final NinebotClient session=client;navigation=new NavigationLoop(new NavigationLoop.Display(){public void start()throws Exception{session.startNavigation();}public void update(MapsState.Sample s,int total)throws Exception{session.guidance(s,total);}public void stop()throws Exception{session.stopNavigation();}});
  }catch(Exception e){if(!closing){status= "Échec de connexion : "+message(e);log(status);}finish();}finally{connecting=false;}}
 private void open(String address,String name,byte[] key)throws Exception{if(closing)throw new InterruptedException();BluetoothAdapter adapter=((BluetoothManager)getSystemService(BLUETOOTH_SERVICE)).getAdapter();if(adapter==null||!adapter.isEnabled())throw new IllegalStateException("Active le Bluetooth.");status="Connexion GATT…";log(status);wire=new BleWire(this,adapter.getRemoteDevice(address));if(closing){wire.close();throw new InterruptedException();}wire.open();log("GATT prêt · Nordic UART · MTU négocié.");client=new NinebotClient(wire,s->{if(!s.startsWith("TX ")&&!s.startsWith("RX "))status=s;log(s);});client.authenticate(name,key,password->{if(!closing)getSharedPreferences("g3",MODE_PRIVATE).edit().putString("pair:"+address,Base64.encodeToString(password,Base64.NO_WRAP)).apply();});}
 private void tick(){if(closing||!connected||client==null||navigation==null)return;try{client.pump();long now=System.currentTimeMillis();
   if(manual.active()){manual.tick(navigation,now,SystemClock.elapsedRealtime());manualActive=manual.active();manualStatus=manual.status(SystemClock.elapsedRealtime());if(!manualActive)log("Envoi manuel terminé (durée atteinte).");}
   else if(testUntil!=0){if(now>=testUntil){testUntil=0;navigation.stop();log("Test écran terminé après 15 secondes.");}else navigation.tick(true,true,new MapsState.Sample(100,300,120,2,1,"Displaytest",now),now);}
   else navigation.tick(armed,MapsState.listenerReady,MapsState.current,now);
   if(armed&&!manual.active()&&MapsState.current==null&&!MapsState.status.equals(lastMapsStatus)){lastMapsStatus=MapsState.status;log(lastMapsStatus);}
   if(now>=nextTelemetryAt){ try{ telemetry=client.telemetry(); }catch(Exception ignored){} nextTelemetryAt=now+2500; }
   boolean active=navigation.active();status=manualActive?manualStatus:active?"Navigation active sur le G3.":!armed?"Connecté · automatique Maps désactivé.":"Connecté · en attente d'une navigation Maps complète.";
   if(active){if(!wake.isHeld()||now-wakeRenewAt>=60000){wake.acquire(10*60*1000L);wakeRenewAt=now;}}else if(wake.isHeld())wake.release();
  }catch(Exception e){log( "Navigation interrompue : "+message(e));status= "Arrêté : "+message(e);try{navigation.stop();}catch(Exception ignored){}
    boolean canRetry=autoReconnect && !closing && lastAddress!=null && !lastAddress.isEmpty();
    closing=true;connected=false;manualActive=false;manualStatus="Envoi manuel inactif · connexion terminée.";BleWire w=wire;if(w!=null)wire.close();if(wake!=null&&wake.isHeld())wake.release();
    if(canRetry){status="Connexion perdue · reconnexion…";log(status);closing=false;connecting=false;worker.schedule(()->{if(!connected&&!connecting&&!closing) {connecting=true; connect(lastAddress,lastName,false);} },5000,TimeUnit.MILLISECONDS);return;}
    main.post(()->{stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();});}}
 void displayTest(){if(!connected||closing){log("Connecte-toi d'abord.");return;}worker.execute(()->{try{if(closing)return;client.stationary();manual.clear();manualActive=false;manualStatus=manual.status(0);navigation.stop();testUntil=System.currentTimeMillis()+15000;log("Test écran synthétique : flèche gauche, 100 m, 15 secondes.");}catch(Exception e){log( "Échec du test écran : "+message(e));}});}
 void stopNavigation(){armed=false;worker.execute(()->{testUntil=0;manual.clear();manualActive=false;manualStatus=manual.status(0);try{if(navigation!=null)navigation.stop();}catch(Exception e){log("Arrêt navigation non confirmé : "+message(e));}});}
 void startManual(ManualSender.Config config){
  if(!connected||closing){log("Connecte-toi d'abord.");return;}
  arm(false);
  worker.execute(()->{if(closing)return;try{testUntil=0;manual.stop(navigation);manual.start(config,SystemClock.elapsedRealtime());manual.tick(navigation,System.currentTimeMillis(),SystemClock.elapsedRealtime());manualActive=true;manualStatus=manual.status(SystemClock.elapsedRealtime());status=manualStatus;log("Envoi manuel démarré · "+(config.repeat?"en continu":"une fois")+" · durée "+config.duration+" s.");}catch(Exception e){manual.clear();manualActive=false;manualStatus="Échec de l'envoi manuel : "+message(e);log(manualStatus);try{navigation.stop();}catch(Exception ignored){}finish();}});
 }
 void stopManual(){if(closing)return;worker.execute(()->{if(!manual.active())return;try{manual.stop(navigation);manualActive=false;manualStatus=manual.status(0);status=manualStatus;log("Envoi manuel arrêté.");}catch(Exception e){log("Arrêt manuel non confirmé : "+message(e));finish();}});}
 private void useMaps(){if(closing)return;worker.execute(()->{if(!manual.active())return;try{manual.stop(navigation);manualActive=false;manualStatus=manual.status(0);log("Envoi manuel terminé ; reprise de l'automatique Maps.");}catch(Exception e){log("Échec du changement de mode : "+message(e));finish();}});}
 interface Job {void run(NinebotClient client)throws Exception;}
 void command(Job job){if(!connected||closing){log("Connecte-toi d'abord.");return;}worker.execute(()->{if(closing)return;try{job.run(client);}catch(Exception e){log( "Réglage échoué : "+message(e));}});}
 void disconnect(){autoReconnect=false;if(closing)return;closing=true;if(!connected){if(wire!=null)wire.close();finish();return;}main.postDelayed(()->finish(),4500);worker.execute(()->{try{if(navigation!=null)navigation.stop();}catch(Exception e){log("Arrêt navigation non confirmé : "+message(e));}finally{finish();}});}
 private void finish(){closing=true;connected=false;manualActive=false;manualStatus="Envoi manuel inactif · connexion terminée.";BleWire w=wire;if(w!=null)w.close();if(wake!=null&&wake.isHeld())wake.release();main.post(()->{stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();});}
 static String message(Exception e){if(e instanceof SecurityException)return "Autorisation Bluetooth manquante.";String m=e.getMessage();return m==null?e.getClass().getSimpleName():m;}
 @Override public void onDestroy(){closing=true;connected=false;manualActive=false;manualStatus="Envoi manuel inactif · connexion terminée.";if(wire!=null)wire.close();worker.shutdownNow();if(wake!=null&&wake.isHeld())wake.release();main.removeCallbacksAndMessages(null);instance=null;if(!status.startsWith("Échec de connexion")&&!status.startsWith("Angehalten"))status="Non connecté.";log("Connexion terminée.");super.onDestroy();}
 @Override public IBinder onBind(Intent intent){return null;}
}
