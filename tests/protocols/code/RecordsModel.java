package ru.practice.medcard;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.MutableLiveData;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Состояние карты и черновика находится в HomeViewModel до выхода из аккаунта. */
final class RecordsModel {
    static final String REVIEW="review", COURSE="courses", MED="meds", VISIT="visits", INTAKE="intakes";
    static final ZoneId ZONE=ZoneId.of("Europe/Moscow");
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final MutableLiveData<Integer> updates=new MutableLiveData<>();
    final Map<String,String> draft=new HashMap<>();
    private JSONObject data;
    private int generation;
    LocalDate loadedDay;
    JSONObject find(String key,long target){
        for(JSONObject row:rows(key))if(row.optLong("id")==target)return row;
        return new JSONObject();
    }
    String kind="", form="";
    long id,parentId;
    String parentKind="";
    private final Deque<Map.Entry<String,Long>> path=new ArrayDeque<>();
    void pushPage(){
        if(!parentKind.isEmpty())path.push(new AbstractMap.SimpleEntry<>(parentKind,parentId));
        parentKind=kind;parentId=id;
    }
    void popPage(){
        kind=parentKind;id=parentId;
        draft.clear();form="";error=0;
        Map.Entry<String,Long> previous=path.poll();
        parentKind=previous==null?"":previous.getKey();
        parentId=previous==null?0:previous.getValue();
    }
    boolean busy, saving, saved;
    boolean reviewOnLoad=true;
    int error;

    void reset() {
        generation++;
        reviewOnLoad=true;
        data=null;loadedDay=null;
        busy=saving=saved=false;
        error=0;
        clearPage();
    }

    void clearPage() {
        kind=form=parentKind="";
        parentId=0;path.clear();
        id=0;
        draft.clear();
        if (data!=null) error=0;
    }

    boolean ready() { return data!=null; }

    List<JSONObject> rows(String key) {
        List<JSONObject> result=new ArrayList<>();
        JSONArray list=data==null ? null : data.optJSONArray(key);
        if (list!=null) for(int i=0;i<list.length();i++) result.add(list.optJSONObject(i));
        return result;
    }

    JSONObject current() {
        for(JSONObject row:rows(kind)) if(row.optLong("id")==id) return row;
        return new JSONObject();
    }

    void send(String token, Map<String,String> changes, HomeViewModel home) {
        if(busy || token==null) return;
        busy=true;
        saving=changes!=null;
        error=0;
        int ticket=generation;
        LocalDate focus=home.day;
        if(saving)changes.put("focus",focus.toString());
        JSONObject body=saving ? new JSONObject(changes) : null;
        updates.setValue(ticket);
        worker.execute(() -> {
            JSONObject result=null;
            int message=0;
            try { result=request(token,body,focus); }
            catch(ApiError ex) { message=ex.message; }
            catch(Exception ex) { message=AuthRepository.networkError(ex); }
            final int failure=message;
            final JSONObject response=result;
            new Handler(Looper.getMainLooper()).post(() -> {
                if(ticket!=generation) return;
                busy=saving=false;
                error=failure;
                if(failure==0) {
                    data=response;
                    loadedDay=focus;
                    if(body!=null) afterSave(body,home);
                }
                updates.setValue(ticket);
            });
        });
    }

    private void afterSave(JSONObject command, HomeViewModel home) {
        saved=true;
        form="";
        draft.clear();
        switch(command.optString("action")) {
            case "mark":
                if(!kind.equals(REVIEW))id=data.optLong("saved");
                break;
            case "course": case "finishCourse":
                id=data.optLong("saved");
                home.completed=current().optString("status").equals("completed");
                if(home.tab==HomeViewModel.Tab.MEDS && parentKind.isEmpty())home.courses=true;
                break;
            case "courseLink":break;
            case "deleteCourse":
                clearPage();
                home.tab=HomeViewModel.Tab.MEDS;
                home.courses=true;
                break;
            case "deleteMedicine": case "deleteVisit": case "cancelIntake":
                clearPage();
                break;
            case "link":case "snooze":break;
            case "schedule":
                parentKind="";
                parentId=0;path.clear();
                kind=INTAKE;
                home.tab=HomeViewModel.Tab.JOURNAL;
                home.day=LocalDateTime.parse(command.optString("time")).toLocalDate();
                home.expanded=false;
                id=data.optLong("saved");
                break;
            default:
                id=data.optLong("saved");
                if(home.tab==HomeViewModel.Tab.MEDS) home.all=true;
                if(home.tab==HomeViewModel.Tab.VISITS) home.history=history(current());
                if(home.tab==HomeViewModel.Tab.JOURNAL && kind.equals(VISIT))
                    home.day=when(current()).toLocalDate();
        }
    }

    static LocalDateTime when(JSONObject row) { return LocalDateTime.parse(row.optString("time")); }
    static boolean history(JSONObject row) {
        return !row.optString("status").equals("planned") || when(row).isBefore(LocalDateTime.now(ZONE));
    }

    private static final class ApiError extends Exception {
        final int message;
        ApiError(int message) { this.message=message; }
    }

    private JSONObject request(String token, JSONObject body,LocalDate focus) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(BuildConfig.API+"/records?focus="+focus).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(120000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Authorization","Bearer "+token);
            if(body!=null) {
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
                conn.setDoOutput(true);
                try(OutputStream out=conn.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int code=conn.getResponseCode();
            if(code==401) throw new ApiError(R.string.expired);
            if(code==400) throw new ApiError(R.string.bad_record);
            if(code==422) throw new ApiError(R.string.course_units);
            if(code==409) throw new ApiError(R.string.linked);
            if(code==404) throw new ApiError(R.string.unavailable);
            if(code!=200) throw new IOException();
            try(BufferedReader in=new BufferedReader(new InputStreamReader(conn.getInputStream(),StandardCharsets.UTF_8))) {
                StringBuilder json=new StringBuilder();
                String line;
                while((line=in.readLine())!=null) json.append(line);
                JSONObject result=new JSONObject(json.toString());
                result.getJSONArray(MED);
                result.getJSONArray(VISIT);
                result.getJSONArray(INTAKE);
                return result;
            }
        } finally { conn.disconnect(); }
    }
}
