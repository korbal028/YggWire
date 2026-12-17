package org.yggwire.android;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int BG=Color.rgb(14,25,29),TEAL=Color.rgb(70,229,207),TEXT=Color.rgb(231,243,240),MUTED=Color.rgb(126,153,158);
    private Store store;private List<Profile> profiles;private int selected;
    private TextView state,hint,mode,log;private PowerView power;private Spinner selector;private Button plus,delete;
    private final Handler handler=new Handler(Looper.getMainLooper());private boolean syncing;
    private Profile pending;
    private final Runnable poll=new Runnable(){public void run(){refreshState();handler.postDelayed(this,500);}};
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable rounded(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));d.setStroke(dp(1),Color.rgb(41,64,71));return d;}
    private TextView text(String value,int size,int color){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(color);return v;}
    private Button button(String value){Button b=new Button(this);b.setText(value);b.setAllCaps(false);b.setTextColor(TEXT);b.setBackground(rounded(Color.rgb(20,39,44),12));return b;}
    private void space(LinearLayout layout,int height){layout.addView(new View(this),new LinearLayout.LayoutParams(1,dp(height)));}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);store=new Store(this);profiles=store.load();selected=Math.max(0,Math.min(store.selected(),profiles.size()-1));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(28),dp(26),dp(24),dp(20));scroll.addView(root);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((view,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());view.setPadding(dp(28)+bars.left,dp(26)+bars.top,dp(24)+bars.right,dp(20)+bars.bottom);return insets;});}

        TextView brand=text("YggWire",27,TEXT);brand.setTypeface(null,Typeface.BOLD);root.addView(brand);root.addView(text("Ваш маршрут через Yggdrasil",13,MUTED));
        root.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));space(root,24);
        state=text("Не подключено",21,TEXT);state.setGravity(Gravity.CENTER);state.setTypeface(null,Typeface.BOLD);root.addView(state);
        hint=text("",13,MUTED);hint.setGravity(Gravity.CENTER);hint.setPadding(0,dp(12),0,0);root.addView(hint,new LinearLayout.LayoutParams(-1,dp(76)));
        power=new PowerView(this);LinearLayout.LayoutParams powerParams=new LinearLayout.LayoutParams(dp(215),dp(215));powerParams.gravity=Gravity.CENTER;root.addView(power,powerParams);
        plus=button("+");plus.setTextSize(27);plus.setTextColor(TEAL);plus.setContentDescription("Добавить подключение");plus.setBackground(rounded(Color.rgb(20,39,44),28));LinearLayout.LayoutParams plusParams=new LinearLayout.LayoutParams(dp(52),dp(52));plusParams.gravity=Gravity.CENTER;plusParams.topMargin=dp(10);root.addView(plus,plusParams);
        space(root,24);LinearLayout row=new LinearLayout(this);selector=new Spinner(this);selector.setBackground(rounded(Color.rgb(20,39,44),12));selector.setContentDescription("Выбранный сервер");row.addView(selector,new LinearLayout.LayoutParams(0,dp(52),1));delete=button("×");delete.setContentDescription("Удалить выбранный сервер");LinearLayout.LayoutParams removeParams=new LinearLayout.LayoutParams(dp(48),dp(52));removeParams.leftMargin=dp(8);row.addView(delete,removeParams);root.addView(row);
        mode=text("Добавьте свой сервер",13,MUTED);mode.setGravity(Gravity.CENTER);mode.setPadding(0,dp(12),0,0);root.addView(mode);
        root.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));space(root,20);
        Button diagnostics=button("Журнал подключения");root.addView(diagnostics,new LinearLayout.LayoutParams(-1,dp(44)));
        log=text("",11,MUTED);log.setTextIsSelectable(true);log.setVisibility(View.GONE);root.addView(log);
        Button copyLog=button("Копировать журнал");copyLog.setVisibility(View.GONE);root.addView(copyLog);copyLog.setOnClickListener(v->{getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("YggWire diagnostics",GuardVpnService.logs()));Toast.makeText(this,"Журнал скопирован",Toast.LENGTH_SHORT).show();});
        TextView footer=text("Yggdrasil внутри · без root",12,MUTED);footer.setGravity(Gravity.CENTER);footer.setPadding(0,dp(16),0,0);root.addView(footer);
        diagnostics.setOnClickListener(v->{log.setVisibility(log.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);log.setText(GuardVpnService.logs());copyLog.setVisibility(log.getVisibility());});
        plus.setOnClickListener(v->addProfile());delete.setOnClickListener(v->{if(!profiles.isEmpty()){profiles.remove(selected);selected=Math.max(0,selected-1);save();refreshProfiles();}});
        selector.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){if(!syncing&&!profiles.isEmpty()){selected=pos;save();refreshState();}}});
        power.setOnClickListener(v->{if(GuardVpnService.connected||GuardVpnService.busy){startService(new Intent(this,GuardVpnService.class).setAction(GuardVpnService.STOP));return;}if(profiles.isEmpty()){addProfile();return;}prepareVpn();});
        refreshProfiles();
        if(!Backend.available()){GuardVpnService.state="Предпросмотр интерфейса";GuardVpnService.detail="В этой сборке нет VPN-ядра. Для подключения нужна полная сборка APK.";}
    }
    private void save(){store.save(profiles,selected);}
    private void refreshProfiles(){syncing=true;List<String> names=new ArrayList<>();for(Profile p:profiles)names.add(p.name);ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,names);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);selector.setAdapter(adapter);if(!names.isEmpty())selector.setSelection(selected);syncing=false;refreshState();}
    private void refreshState(){if(state==null)return;state.setText(GuardVpnService.state);hint.setText(GuardVpnService.detail);boolean running=GuardVpnService.busy||GuardVpnService.connected;power.busy=GuardVpnService.busy;power.active=GuardVpnService.connected;power.invalidate();plus.setEnabled(!running);delete.setEnabled(!running&&!profiles.isEmpty());selector.setEnabled(!running);mode.setText(profiles.isEmpty()?"Добавьте свой сервер":"WireGuard через Yggdrasil");if(log.getVisibility()==View.VISIBLE)log.setText(GuardVpnService.logs());}
    private void prepareVpn(){if(!Backend.available()){new AlertDialog.Builder(this).setTitle("Нужна полная сборка").setMessage("В этом APK есть только интерфейс. Сетевой модуль yggwire.aar не включён; подключение недоступно.").setPositiveButton("Понятно",null).show();return;}
        pending=profiles.get(selected);Intent request=VpnService.prepare(this);if(request!=null)startActivityForResult(request,100);else startVpn();}
    @Override protected void onActivityResult(int code,int result,Intent data){super.onActivityResult(code,result,data);if(code==100&&result==RESULT_OK)startVpn();else if(code==100){GuardVpnService.detail="Разрешение VPN не предоставлено.";refreshState();}}
    private void startVpn(){try{if(pending==null)return;Intent i=new Intent(this,GuardVpnService.class).setAction(GuardVpnService.START).putExtra("profile",pending.json().toString());startForegroundService(i);if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},101);}catch(Exception e){GuardVpnService.detail=e.getMessage();refreshState();}}
    private EditText field(String placeholder,String value,int input){EditText e=new EditText(this);e.setHint(placeholder);e.setText(value);e.setSingleLine(true);e.setInputType(input);return e;}
    private void addProfile(){new AlertDialog.Builder(this).setTitle("Добавить подключение").setItems(new String[]{"Импортировать ygg://","Установить сервер по SSH","Экспортировать выбранный ygg://","Пиры выбранного подключения"},(d,which)->{if(which==0)importLink();else if(which==1)serverForm();else if(which==2)exportLink();else editPeers();}).show();}
    private void error(Throwable e){new AlertDialog.Builder(this).setTitle("YggWire").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("Закрыть",null).show();}
    private void append(Profile p){try{int index=-1;for(int i=0;i<profiles.size();i++)if(profiles.get(i).raw.optString("id").equals(p.raw.optString("id")))index=i;if(index<0){profiles.add(p);selected=profiles.size()-1;}else{profiles.set(index,p);selected=index;}save();refreshProfiles();}catch(Exception e){error(e);}}
    private void importLink(){EditText link=new EditText(this);link.setHint("ygg://v1/…#…");new AlertDialog.Builder(this).setTitle("Импорт ygg://").setView(link).setPositiveButton("Добавить",(d,w)->{try{append(Profile.from(new org.json.JSONObject(org.yggwire.mobile.Mobile.decodeLink(link.getText().toString()))));}catch(Exception e){error(e);}}).setNegativeButton("Отмена",null).show();}
    private void exportLink(){if(profiles.isEmpty())return;try{String link=org.yggwire.mobile.Mobile.encodeProfile(profiles.get(selected).json().toString());EditText text=new EditText(this);text.setText(link);text.setSelectAllOnFocus(true);new AlertDialog.Builder(this).setTitle("Ключ доступа к VPN").setMessage("Получатель полной ссылки сможет подключиться. Один профиль — одно активное устройство.").setView(text).setPositiveButton("Копировать",(d,w)->getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("YggWire",link))).setNegativeButton("Закрыть",null).show();}catch(Exception e){error(e);}}
    private void editPeers(){
        if(profiles.isEmpty()){new AlertDialog.Builder(this).setMessage("Сначала импортируйте подключение").setPositiveButton("Хорошо",null).show();return;}
        final Profile original=profiles.get(selected);EditText peers=new EditText(this);peers.setSingleLine(false);peers.setMinLines(4);
        org.json.JSONArray current=original.raw.optJSONArray("peers");StringBuilder text=new StringBuilder();if(current!=null)for(int i=0;i<current.length();i++){if(i>0)text.append('\n');text.append(current.optString(i));}peers.setText(text.toString());
        final AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Пиры Yggdrasil").setMessage("По одному URI tcp://, tls:// или quic:// в строке. Изменения применятся при следующем подключении.").setView(peers).setPositiveButton("Сохранить",null).setNegativeButton("Отмена",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{try{org.json.JSONObject updated=new org.json.JSONObject(original.json().toString());org.json.JSONArray list=new org.json.JSONArray();for(String p:peers.getText().toString().split("\\n"))if(!p.trim().isEmpty())list.put(p.trim());updated.put("peers",list);org.yggwire.mobile.Mobile.encodeProfile(updated.toString());append(Profile.from(updated));dialog.dismiss();}catch(Exception e){error(e);}}));dialog.show();
    }
    private void serverForm(){
        ScrollView scroll=new ScrollView(this);LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(20),dp(8),dp(20),0);scroll.addView(form);
        EditText name=field("Название","Мой VPS",1),host=field("IP / домен / Ygg IPv6","",1),port=field("SSH порт","22",2),user=field("Пользователь","root",1),password=field("Пароль SSH","",129),keypass=field("Пароль ключа","",129),sudo=field("Пароль sudo (если нужен)","",129);
        EditText key=new EditText(this);key.setHint("Или приватный SSH ключ (PEM / OpenSSH)");key.setSingleLine(false);key.setMinLines(2);key.setInputType(1|0x80|0x20000);EditText peers=new EditText(this);peers.setSingleLine(false);peers.setText(Profile.DEFAULT_PEER);
        for(View v:new View[]{name,host,port,user,password,key,keypass,sudo,text("Пиры Yggdrasil — по одному в строке",12,MUTED),peers,text("VPS: Debian / Ubuntu, root или sudo. Учётные данные SSH не сохраняются.",12,MUTED)})form.addView(v);
        new AlertDialog.Builder(this).setTitle("Установка на сервер по SSH").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Продолжить",(d,w)->{try{org.json.JSONObject req=new org.json.JSONObject();req.put("name",name.getText());req.put("host",host.getText().toString().trim());req.put("port",Integer.parseInt(port.getText().toString()));req.put("user",user.getText().toString().trim());req.put("password",password.getText());req.put("private_key",key.getText());req.put("key_password",keypass.getText());req.put("sudo_password",sudo.getText());org.json.JSONArray list=new org.json.JSONArray();for(String p:peers.getText().toString().split("\\n"))if(!p.trim().isEmpty())list.put(p.trim());req.put("peers",list);installServer(req.toString());}catch(Exception e){error(e);}}).show();
    }
    private void installServer(String request){
        final android.app.ProgressDialog progress=new android.app.ProgressDialog(this);progress.setTitle("YggWire");progress.setMessage("Проверка SSH сервера…");progress.setCancelable(false);progress.show();
        new Thread(()->{org.yggwire.mobile.Admin admin=null;try{admin=org.yggwire.mobile.Mobile.newAdmin(request);final org.yggwire.mobile.Admin current=admin;String fp=admin.fingerprint();runOnUiThread(()->{progress.dismiss();new AlertDialog.Builder(this).setTitle("Проверка SSH сервера").setMessage(fp+"\n\nСверьте отпечаток с сервером. Доверять этому ключу и установить YggWire?").setNegativeButton("Отмена",(d,w)->current.close()).setOnCancelListener(d->current.close()).setPositiveButton("Установить",(d,w)->{
            progress.setMessage("Установка Yggdrasil и WireGuard…");progress.setButton(android.app.ProgressDialog.BUTTON_NEGATIVE,"Отмена",(dialog,which)->current.close());progress.show();
            final Runnable poll=new Runnable(){public void run(){if(progress.isShowing()){progress.setMessage(current.status());handler.postDelayed(this,500);}}};handler.post(poll);
            new Thread(()->{try{String raw=current.install(fp);runOnUiThread(()->{progress.dismiss();try{append(Profile.from(new org.json.JSONObject(raw)));new AlertDialog.Builder(this).setTitle("Сервер готов").setMessage("Подключение добавлено. Нажмите кнопку питания.").setPositiveButton("Хорошо",null).show();}catch(Exception e){error(e);}});}catch(Exception e){runOnUiThread(()->{progress.dismiss();error(e);});}finally{current.close();}},"yggwire-install").start();
        }).show();});}catch(Exception e){if(admin!=null)admin.close();runOnUiThread(()->{progress.dismiss();error(e);});}},"yggwire-ssh").start();
    }
    @Override protected void onResume(){super.onResume();handler.post(poll);}
    @Override protected void onPause(){handler.removeCallbacks(poll);super.onPause();}
}
