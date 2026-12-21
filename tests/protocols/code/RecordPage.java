package ru.practice.medcard;

import android.app.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.time.*;
import org.json.JSONObject;
import static ru.practice.medcard.RecordsModel.*;
import static android.view.ViewGroup.LayoutParams.*;

/** Карточки и редактирование записей. Данные формы сохраняются в памяти модели. */
final class RecordPage extends RecordUi {
    private final Map<String,EditText> inputs=new LinkedHashMap<>();
    private LinearLayout content;
    private JSONObject item;

    RecordPage(MainActivity host,HomeViewModel state,AuthViewModel auth,Runnable display) {
        super(host,state,auth,display);
    }

    void render(FrameLayout page,Runnable back) {
        host.getLayoutInflater().inflate(R.layout.record_page,page,true);
        content=page.findViewById(R.id.content);
        page.findViewById(R.id.recordBack).setOnClickListener(v->back.run());
        item=model.current();
        if(model.saving) {
            label(content,str(R.string.saving),18,GREY);
            return;
        }
        if(model.error!=0) label(content,str(model.error),15,ORANGE);
        if(model.kind.equals(REVIEW)) review(back);
        else if(model.kind.equals(COURSE)) new CoursePage(this).render(content,back,this::askNotifications);
        else if(!model.form.isEmpty()) form();
        else card();
    }

    private void review(Runnable back){
        List<JSONObject> pending=unreviewed();
        label(content,str(R.string.review_title),23,LIGHT);
        label(content,str(R.string.review_count,pending.size()),15,ORANGE);
        if(!pending.isEmpty()){
            JSONObject event=pending.get(0);
            LinearLayout panel=group(content,R.drawable.panel,true);
            panel.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView icon=new ImageView(host);icon.setImageResource(R.drawable.course_pill);
            panel.addView(icon,dp(72),dp(72));
            label(panel,value(event,"name"),22,LIGHT);
            label(panel,dose(event),17,GREEN);
            label(panel,moment(when(event)),16,GREY);
            label(content,str(R.string.review_note),15,GREY).setPadding(0,dp(18),0,0);
            button(content,R.string.review_taken,true,()->reviewMark(event,"taken"));
            button(content,R.string.review_skip,false,()->reviewMark(event,"missed")).setTextColor(ORANGE);
        }
        button(content,R.string.review_later,false,back);
    }

    private void reviewMark(JSONObject event,String result){
        Map<String,String> request=command("mark");
        request.put("id",event.optString("id"));
        request.put("status",result);
        model.send(auth.token(),request,state);
    }

    private void card() {
        boolean med=model.kind.equals(MED), visit=model.kind.equals(VISIT);
        int title=med?R.string.drug_card:visit?R.string.visit_card:R.string.intake_card;
        label(content,str(title),23,LIGHT);
        LinearLayout head=group(content,R.drawable.panel,true);
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView icon=new ImageView(host);
        icon.setImageResource(visit?R.drawable.art_visits:R.drawable.art_meds);
        head.addView(icon,dp(88),dp(80));
        label(head,value(item,visit?"specialist":"name"),22,LIGHT).setGravity(Gravity.CENTER);
        if(med) {
            label(head,value(item,"type"),15,GREEN);
            info(R.string.description,"description");
            button(content,R.string.new_course,true,()->new CoursePage(this).start(item));
            button(content,R.string.plan,false,()->edit("schedule"));
            button(content,R.string.edit,false,()->edit("medicine"));
            label(content,str(R.string.courses),18,LIGHT).setPadding(0,dp(20),0,0);
            boolean any=false;
            for(JSONObject i:model.rows(COURSE)) if(i.optLong("medicine")==model.id) {
                any=true;
                new CoursePage(this).summary(content,i);
            }
            if(!any) label(content,str(R.string.schedule_none),15,GREY);
        } else event(head,visit);
        if(!med&&!visit){
            JSONObject course=model.find(COURSE,item.optLong("course"));
            if(course.optInt("days")!=1||course.optInt("total")!=1||!course.isNull("visit"))return;
        }
        button(content,R.string.delete,false,this::confirm).setTextColor(ORANGE);
    }

    private void event(LinearLayout head,boolean visit) {
        if(!visit) label(head,dose(item),18,LIGHT);
        label(head,moment(when(item)),15,GREY);
        label(head,str(status(item)),16,status(item)==R.string.missed?ORANGE:GREEN);
        if(visit) {
            info(R.string.institution,"institution");
            info(R.string.reason,"reason");
            info(R.string.diagnosis,"diagnosis");
            info(R.string.note,"note");
            for(JSONObject other:model.rows(VISIT)) {
                if(other.optLong("id")==item.optLong("previous")||other.optLong("previous")==model.id)
                    row(content,VISIT,other,false);
            }
            for(JSONObject i:model.rows(COURSE)) if(i.optLong("visit")==model.id){
                new CoursePage(this).summary(content,i);
                if(!i.optString("instructions","").isEmpty()) label(content,value(i,"instructions"),15,GREY);
                button(content,R.string.edit_link,false,()->link(i));
                button(content,R.string.unlink,false,()->attach(i,null));
            }
            if(status(item)==R.string.moved) return;
            button(content,R.string.new_course,false,()->new CoursePage(this).start(item));
            button(content,R.string.add_link,false,this::pick);
            button(content,R.string.edit,false,()->edit("visit"));
            if(status(item)==R.string.planned) button(content,R.string.move,false,()->edit("move"));
        }
        else {
            info(R.string.instructions,"instructions");
            for(JSONObject v:model.rows(VISIT)) if(v.optLong("id")==item.optLong("visit")) row(content,VISIT,v,false);
            if(!item.isNull("postponed")) label(content,str(R.string.snoozed,moment(LocalDateTime.parse(item.optString("postponed")))),15,GREEN);
            if(status(item)==R.string.planned && !when(item).isAfter(LocalDateTime.now(ZONE)))
                button(content,R.string.snooze,false,()->{askNotifications();model.send(auth.token(),command("snooze"),state);});
        }
        if(when(item).isAfter(LocalDateTime.now(ZONE))) {
            label(content,str(R.string.only_due),15,GREY);
        }
        else {
            if(status(item)!=R.string.taken && status(item)!=R.string.attended)
                button(content,visit?R.string.attended:R.string.take,true,()->mark(visit,visit?"attended":"taken"));
            if(status(item)!=R.string.missed)
                button(content,R.string.skip,false,()->mark(visit,"missed"));
        }
        if(!visit && item.has("course"))button(content,R.string.open_course,false,()->open(COURSE,model.find(COURSE,item.optLong("course"))));
        if(!visit) button(content,R.string.open_med,false,()-> {
            for(JSONObject med:model.rows(MED)) if(med.optLong("id")==item.optLong("medicine")) {
                open(MED,med);
                return;
            }
        });
    }

    private void info(int title,String key) {
        if(value(item,key).isEmpty()) return;
        LinearLayout box=group(content,R.drawable.field,true);
        label(box,str(title),13,GREY);
        label(box,value(item,key),16,LIGHT);
    }

    private void pick() {
        java.util.List<JSONObject> free=model.rows(COURSE);
        free.removeIf(i->!i.isNull("visit"));
        if(free.isEmpty()){Toast.makeText(host,R.string.no_free,Toast.LENGTH_LONG).show();return;}
        String[] names=new String[free.size()];
        for(int j=0;j<names.length;j++){
            JSONObject i=free.get(j);
            names[j]=i.optString("name")+" · "+dose(i)+"\n"+i.optString("start")+" · "+i.optString("times");
        }
        new AlertDialog.Builder(host).setTitle(R.string.add_link).setItems(names,(d,j)->link(free.get(j))).show();
    }

    private void link(JSONObject i) {
        EditText note=new EditText(host);
        note.setHint(R.string.instructions);
        note.setText(value(i,"instructions"));
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
        new AlertDialog.Builder(host).setTitle(i.optString("name")).setView(note)
            .setNegativeButton(R.string.cancel,null)
            .setPositiveButton(R.string.save,(d,j)->attach(i,note.getText().toString())).show();
    }

    private void attach(JSONObject i,String note) {
        Map<String,String> data=command("courseLink");
        data.put("id",i.optString("id"));
        if(note!=null){data.put("visitId",Long.toString(model.id));data.put("note",note);}
        model.send(auth.token(),data,state);
    }

    private void mark(boolean visit,String status) {
        Map<String,String> request=command(visit?"result":"mark");
        request.put("status",status);
        model.send(auth.token(),request,state);
    }

    private Map<String,String> command(String action) {
        Map<String,String> data=new HashMap<>();
        data.put("action",action);
        if(model.id!=0) data.put("id",Long.toString(model.id));
        return data;
    }

    private void confirm() {
        String action=model.kind.equals(MED)?"deleteMedicine":model.kind.equals(VISIT)?"deleteVisit":"cancelIntake";
        new AlertDialog.Builder(host).setTitle(R.string.remove_title).setMessage(R.string.remove_note)
            .setNegativeButton(R.string.cancel,null)
            .setPositiveButton(R.string.delete,(d,i)->model.send(auth.token(),command(action),state)).show();
    }

    private void edit(String form) {
        model.form=form;
        model.draft.clear();
        model.error=0;
        display.run();
    }

    private void form() {
        boolean fresh=model.id==0;
        switch(model.form) {
            case "medicine" -> {
                label(content,str(fresh?R.string.new_med:R.string.edit_med),24,LIGHT);
                input("name",R.string.drug_name,100);
                options("type",R.string.drug_type,strArray(R.array.med_types));
                input("description",R.string.description,2000);
            }
            case "move" -> {
                label(content,str(R.string.move),24,LIGHT);
                label(content,str(R.string.move_hint),15,GREY);
                dateFields();
            }
            case "visit" -> {
                label(content,str(fresh?R.string.new_visit:R.string.edit_visit),24,LIGHT);
                input("specialist",R.string.specialist,100);
                dateFields();
                input("institution",R.string.institution,150);
                input("reason",R.string.reason,1000);
                input("diagnosis",R.string.diagnosis,1000);
                input("note",R.string.note,2000);
            }
            case "schedule" -> {
                label(content,str(R.string.one_time),24,LIGHT);
                label(content,value(item,"name"),18,GREEN);
                dateFields();
                input("dose",R.string.dose,11);
                options("unit",R.string.unit,units(value(item,"type")));
            }
        }
        button(content,R.string.save,true,this::save);
    }

    private String[] strArray(int id) { return host.getResources().getStringArray(id); }
    String[] units(String kind) {
        String[] units=strArray(R.array.units);
        int type=Arrays.asList(strArray(R.array.med_types)).indexOf(kind);
        int[] allowed=switch(type) {
            case 0,1 -> new int[]{0,1,2};
            case 2,5 -> new int[]{3,1};
            case 3 -> new int[]{6};
            case 4 -> new int[]{4,3};
            case 6,7,8 -> new int[]{2,1};
            case 9 -> new int[]{5};
            default -> new int[]{0,1,2,3,4,5,6};
        };
        String[] choices=new String[allowed.length];
        for(int i=0;i<choices.length;i++) choices[i]=units[allowed[i]];
        return choices;
    }

    private void input(String key,int title,int max) {
        EditText field=new EditText(host);
        field.setTextSize(16);
        field.setTextColor(LIGHT);
        field.setHintTextColor(GREY);
        field.setBackgroundResource(R.drawable.field);
        field.setPadding(dp(16),dp(12),dp(16),dp(12));
        field.setMinHeight(dp(54));
        field.setHint(str(title));
        field.setContentDescription(str(title));
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        if(max<200) field.setSingleLine();
        if(key.equals("dose")) field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setText(model.draft.getOrDefault(key,value(item,key)));
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {model.draft.put(key,s.toString());}
            public void afterTextChanged(Editable s) {}
        });
        inputs.put(key,field);
        label(content,str(title),14,GREY).setPadding(0,dp(16),0,dp(6));
        content.addView(field,MATCH_PARENT,WRAP_CONTENT);
    }
    private void options(String key,int label,String[] values) {
        String original=value(item,key);
        model.draft.putIfAbsent(key,original.isEmpty()?values[0]:original);
        TextView choice=button(content,label,false,()->new AlertDialog.Builder(host)
            .setTitle(label).setItems(values,(dialog,index)->{
                model.draft.put(key,values[index]);
                display.run();
            }).show());
        choice.setText(str(R.string.time_label,str(label),model.draft.get(key)));
    }

    private LocalDateTime time() { return LocalDateTime.parse(model.draft.get("time")); }

    private void dateFields() {
        LocalDate day=state.tab==HomeViewModel.Tab.JOURNAL?state.day:LocalDate.now(ZONE);
        LocalDateTime defaultTime=day.atTime(LocalTime.now(ZONE).withSecond(0).withNano(0));
        model.draft.putIfAbsent("time",item.has("time")?value(item,"time"):defaultTime.toString());
        LocalDateTime at=time();
        TextView date=button(content,R.string.day,false,()->{
            LocalDateTime current=time();
            new DatePickerDialog(host,(p,y,m,d)->{
                model.draft.put("time",LocalDate.of(y,m+1,d).atTime(current.toLocalTime()).toString());
                display.run();
            },current.getYear(),current.getMonthValue()-1,current.getDayOfMonth()).show();
        });
        date.setText(str(R.string.time_label,str(R.string.day),DATE.format(at)));
        TextView clock=button(content,R.string.clock,false,()->new TimePickerDialog(host,(p,h,m)->{
            model.draft.put("time",time().withHour(h).withMinute(m).toString());
            display.run();
        },at.getHour(),at.getMinute(),true).show());
        clock.setText(str(R.string.time_label,str(R.string.clock),CLOCK.format(at)));
    }

    private void askNotifications(){
        if(android.os.Build.VERSION.SDK_INT>=33 && host.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            if(host.getPreferences(0).getBoolean("asked",false)) Toast.makeText(host,R.string.blocked,Toast.LENGTH_LONG).show();
            else{
                host.getPreferences(0).edit().putBoolean("asked",true).apply();
                host.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},51);
            }
        }
    }
    private void save() {
        if(model.form.equals("move") && (!time().isAfter(LocalDateTime.now(ZONE))||time().equals(when(item)))){
            Toast.makeText(host,R.string.move_hint,Toast.LENGTH_LONG).show();return;
        }
        Map<String,String> fields=command(model.form);
        fields.putAll(model.draft);
        for(Map.Entry<String,EditText> entry:inputs.entrySet()) {
            String key=entry.getKey();
            EditText field=entry.getValue();
            String text=field.getText().toString().trim();
            if(key.equals("dose")) {
                text=text.replace(',','.');
                if(!text.matches("[0-9]{1,8}([.][0-9]{1,2})?") || Double.parseDouble(text)<=0) {
                    showFieldError(field,R.string.invalid_dose);
                    field.requestFocus();
                    return;
                }
            } else if((key.equals("name") || key.equals("specialist")) && text.isEmpty()) {
                showFieldError(field,R.string.required);
                field.requestFocus();
                return;
            }
            fields.put(key,text);
        }
        host.getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(content.getWindowToken(),0);
        if(fields.containsKey("time") && time().isAfter(LocalDateTime.now(ZONE))) askNotifications();
        model.send(auth.token(),fields,state);
    }
}
