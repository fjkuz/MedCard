package ru.practice.medcard;

import android.app.*;
import android.content.*;
import android.os.Build;
import org.json.JSONObject;
import java.time.*;
import java.util.*;
import static ru.practice.medcard.RecordsModel.*;

/** На устройстве остаются только время и идентификатор события. */
public final class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL="schedule";
    private static final int FLAGS=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
    private static SharedPreferences store(Context c){return c.getSharedPreferences("alarms",0);}
    private static PendingIntent alarm(Context c,String key){
        return PendingIntent.getBroadcast(c,0,new Intent(c,ReminderReceiver.class).setAction(key),FLAGS);
    }
    static void sync(Context c,RecordsModel model){
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        Map<String,Long> times=new HashMap<>();
        if(model!=null) for(String kind:new String[]{INTAKE,VISIT}) for(JSONObject row:model.rows(kind)){
            String key=kind+":"+row.optLong("id");
            LocalDateTime at=when(row);
            if(!row.isNull("postponed")) at=LocalDateTime.parse(row.optString("postponed"));
            else if(!"planned".equals(row.optString("status"))) continue;
            long millis=at.atZone(ZONE).toInstant().toEpochMilli();
            if(millis>System.currentTimeMillis()) times.put(key,millis);
        }
        // Ограничиваем очередь будильников устройства. При обновлении карты добавятся следующие события.
        if(times.size()>120){
            List<String> keys=new ArrayList<>(times.keySet());
            keys.sort(Comparator.comparingLong(times::get));
            for(int i=120;i<keys.size();i++)times.remove(keys.get(i));
        }
        SharedPreferences prefs=store(c);
        SharedPreferences.Editor edit=prefs.edit();
        for(String key:prefs.getAll().keySet()) if(!times.containsKey(key)){
            manager.cancel(alarm(c,key));
            edit.remove(key);
        }
        for(Map.Entry<String,Long> entry:times.entrySet()) {
            long time=entry.getValue();
            PendingIntent alarm=alarm(c,entry.getKey());
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,time,alarm);
            edit.putLong(entry.getKey(),time);
        }
        edit.apply();
        if(model==null)c.getSystemService(NotificationManager.class).cancelAll();
    }
    @Override public void onReceive(Context c,Intent intent){
        String key=intent.getAction();
        if(key==null||!store(c).contains(key))return;
        store(c).edit().remove(key).apply();
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,c.getString(R.string.channel),NotificationManager.IMPORTANCE_HIGH));
        Intent open=new Intent(c,MainActivity.class).setAction(key).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification msg=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_book)
            .setContentTitle(c.getString(R.string.app_name)).setContentText(c.getString(R.string.notice))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c,0,open,FLAGS)).build();
        if(Build.VERSION.SDK_INT<33 || c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED)
            manager.notify(key,1,msg);
    }
}
