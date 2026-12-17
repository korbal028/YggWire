package org.yggwire.android;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.VpnService;
import android.os.*;
import org.json.JSONObject;
import java.io.*;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class GuardVpnService extends VpnService {
    public static final String START="org.yggwire.START",STOP="org.yggwire.STOP";
    public static volatile String state="Не подключено",detail="Добавьте сервер и нажмите кнопку подключения.";
    public static volatile boolean busy=false,connected=false;
    private static final ArrayDeque<String> logs=new ArrayDeque<>();
    private final Object lock=new Object();
    private final AtomicInteger generation=new AtomicInteger();
    private Backend backend;
    private static volatile GuardVpnService instance;
    private ParcelFileDescriptor tun;
    private static final int ID=45;
    static synchronized void log(String line){if(line==null)return;logs.addLast(line);while(logs.size()>150)logs.removeFirst();}
    static String logs(){StringBuilder b=new StringBuilder();synchronized(GuardVpnService.class){for(String l:logs)b.append(l).append('\n');}GuardVpnService service=instance;if(service!=null){Backend nativeSession;synchronized(service.lock){nativeSession=service.backend;}if(nativeSession!=null)try{b.append("\nДиагностика VPN:\n").append(nativeSession.diagnostics());}catch(Exception e){b.append(e.getMessage());}}return b.toString();}
    private void status(int ticket,String value,String hint){synchronized(lock){if(!current(ticket))return;state=value;detail=hint;log(value+": "+hint);if(busy||connected)getSystemService(NotificationManager.class).notify(ID,notification());}}
    @Override public void onCreate(){super.onCreate();instance=this;NotificationChannel channel=new NotificationChannel("vpn","VPN-подключение",NotificationManager.IMPORTANCE_LOW);getSystemService(NotificationManager.class).createNotificationChannel(channel);}
    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,GuardVpnService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"vpn").setSmallIcon(R.drawable.ic_guard).setContentTitle("YggWire").setContentText(state).setOngoing(true).setContentIntent(open).addAction(new Notification.Action.Builder(null,"Отключить",stop).build()).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null||STOP.equals(intent.getAction())){disconnect("Не подключено","Нажмите кнопку для подключения.");return START_NOT_STICKY;}
        if(!START.equals(intent.getAction())||busy||connected)return START_NOT_STICKY;
        if(!Backend.available()){disconnect("VPN-ядро отсутствует","Это сборка интерфейса. Соберите APK с yggwire.aar по инструкции.");return START_NOT_STICKY;}
        busy=true;connected=false;state="Подключение…";
        if(Build.VERSION.SDK_INT>=34)startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(ID,notification());
        final int ticket=generation.incrementAndGet();final String raw=intent.getStringExtra("profile");
        new Thread(()->connect(ticket,raw),"yggwire-connect").start();return START_NOT_STICKY;
    }
    private boolean current(int ticket){return generation.get()==ticket;}
    private void connect(int ticket,String raw){
        Backend local=null;ParcelFileDescriptor descriptor=null;
        try{
            Profile profile=Profile.from(new JSONObject(raw));
            status(ticket,"Подключение к Yggdrasil…","Ожидаем соединения с пирами.");local=new Backend(profile.json().toString(),new Store(this).seed());
            synchronized(lock){if(!current(ticket)){local.close();return;}backend=local;}
            log("Адрес встроенного узла: "+local.address());
            local.waitPeers();log(local.diagnostics());
            status(ticket,"Проверка WireGuard…","Соединение с пирами есть. Ожидаем ответ VPS.");
            synchronized(lock){
                if(!current(ticket))return;
                Builder builder=new Builder().setSession("YggWire · "+profile.name).setMtu(profile.raw.getInt("mtu"))
                    .addAddress(profile.raw.getString("address").split("/")[0],32)
                    .addRoute("0.0.0.0",0).addDnsServer(profile.raw.getString("dns")).setBlocking(false);
                // All native Yggdrasil sockets belong to this UID and use the underlying network.
                // This also covers peer reconnects and DNS bootstrap after Wi-Fi/mobile changes.
                builder.addDisallowedApplication(getPackageName());
                descriptor=builder.establish();if(descriptor==null)throw new IOException("Разрешение VPN отозвано");
                tun=descriptor;local.startTun(descriptor.getFd());
            }
            local.probe();
            synchronized(lock){if(!current(ticket))return;busy=false;connected=true;}
            status(ticket,"Подключено","WireGuard через Yggdrasil · TCP и UDP");
        }catch(Throwable e){if(current(ticket)){log(e.toString());String snapshot="";if(local!=null)try{snapshot=local.diagnostics();}catch(Exception ignored){}disconnect("Не удалось подключиться",e.getMessage()==null?e.toString():e.getMessage(),snapshot);}}
        finally{
            if(!current(ticket)){if(descriptor!=null)try{descriptor.close();}catch(IOException ignored){}if(local!=null)local.close();}
        }
    }
    private void disconnect(String title,String hint){disconnect(title,hint,null);}
    private void disconnect(String title,String hint,String snapshot){
        final Backend old;final ParcelFileDescriptor fd;
        synchronized(lock){generation.incrementAndGet();busy=false;connected=false;state=title;detail=hint;old=backend;backend=null;fd=tun;tun=null;}
        if(fd!=null)try{fd.close();}catch(IOException ignored){}
        if(snapshot!=null&&!snapshot.isEmpty())log("Последняя диагностика VPN:\n"+snapshot);
        if(old!=null)new Thread(()->{if(snapshot==null)try{log("Последняя диагностика VPN:\n"+old.diagnostics());}catch(Exception ignored){}old.close();},"yggwire-stop").start();
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onRevoke(){disconnect("VPN отключён системой","Разрешение отозвано или включён другой VPN.");super.onRevoke();}
    @Override public void onDestroy(){if(instance==this)instance=null;if(busy||connected)disconnect("Не подключено","VPN-сервис остановлен.");else disconnect(state,detail);super.onDestroy();}
}
