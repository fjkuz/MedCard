package ru.practice.medcard;

import android.app.*;
import android.content.res.ColorStateList;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.JSONObject;
import static android.view.ViewGroup.LayoutParams.*;
import static ru.practice.medcard.RecordsModel.*;

/** S-09–13. Карточки и трёхшаговая форма используют один черновик в HomeViewModel. */
final class CoursePage extends RecordUi {
    private static final String[] FREQ={"daily","interval","weekdays"}, LIMIT={"date","days","stock","unlimited"};
    private static final String[] WEEK={"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};
    private static final DateTimeFormatter SHORT=DateTimeFormatter.ofPattern("d MMM yy",Locale.forLanguageTag("ru"));
    private final Map<String,String> d;
    private LinearLayout box;
    private JSONObject item;
    private Runnable notifyUser;

    CoursePage(RecordUi ui){
        super(ui.host,ui.state,ui.auth,ui.display);
        d=model.draft;
    }
    private String[] array(int id){return host.getResources().getStringArray(id);}
    private String get(String k){return d.getOrDefault(k,"");}
    private void set(String k,String v){d.put(k,v);model.error=0;display.run();}
    private void error(int id){Toast.makeText(host,id,Toast.LENGTH_LONG).show();}
    private void weight(View v,int h,int margin){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,h,1);
        p.setMargins(dp(margin),0,dp(margin),0);v.setLayoutParams(p);
    }

    void search(){
        LinearLayout panel=new LinearLayout(host);
        panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(20),dp(10),dp(20),0);
        EditText q=new EditText(host);q.setSingleLine();q.setHint(R.string.course_search);
        q.setText(state.courseQuery);panel.addView(q);
        CheckBox order=new CheckBox(host);order.setText(R.string.course_order);
        order.setChecked(state.early);panel.addView(order);
        new AlertDialog.Builder(host).setTitle(R.string.filters).setView(panel)
            .setPositiveButton(android.R.string.ok,(a,b)->{state.courseQuery=q.getText().toString().trim();state.early=order.isChecked();display.run();})
            .setNeutralButton("Сбросить",(a,b)->{state.courseQuery="";state.early=false;display.run();})
            .setNegativeButton(R.string.cancel,null).show();
    }
    void list(LinearLayout rows){
        List<JSONObject> list=model.rows(COURSE);
        if(state.early)Collections.reverse(list);
        LinearLayout line=null;
        boolean wide=host.getResources().getConfiguration().screenWidthDp>=360 && host.getResources().getConfiguration().fontScale<=1.15;
        for(JSONObject c:list){
            if(state.completed!=done(c)||!value(c,"name").toLowerCase(Locale.ROOT).contains(state.courseQuery.toLowerCase(Locale.ROOT)))continue;
            if(line==null){line=group(rows,0,false);line.setGravity(Gravity.TOP);}
            LinearLayout cell=group(line,R.drawable.field,true);
            weight(cell,WRAP_CONTENT,4);
            cell.setGravity(Gravity.TOP);cell.setPadding(dp(12),dp(12),dp(12),dp(12));
            ImageView icon=new ImageView(host);icon.setImageResource(R.drawable.course_pill);cell.addView(icon,dp(44),dp(40));
            label(cell,value(c,"name"),17,LIGHT);
            label(cell,dose(c),14,ORANGE);
            label(cell,dates(c),13,GREY);
            progress(cell,c);
            cell.setFocusable(true);cell.setOnClickListener(v->open(COURSE,c));
            if(!wide || line.getChildCount()==2)line=null;
        }
        if(line!=null){View blank=new Space(host);line.addView(blank);weight(blank,1,4);}
    }
    private boolean done(JSONObject c){return "completed".equals(value(c,"status"));}
    private String dates(JSONObject c){
        return SHORT.format(LocalDate.parse(value(c,"start")))+" — "+
            (c.isNull("end")?(c.isNull("stock")?"∞":"по запасу"):SHORT.format(LocalDate.parse(value(c,"end"))));
    }
    void summary(LinearLayout parent,JSONObject c){
        LinearLayout tile=group(parent,R.drawable.field,true);
        label(tile,value(c,"name")+"  ·  "+dose(c),17,LIGHT);
        label(tile,dates(c),14,GREY);
        label(tile,value(c,"times").replace(",", "   ·   "),15,done(c)?GREY:GREEN);
        tile.setOnClickListener(v->open(COURSE,c));tile.setFocusable(true);
    }
    private void progress(LinearLayout parent,JSONObject c){
        int taken=c.optInt("taken"),past=c.optInt("past");
        ProgressBar bar=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(Math.max(1,past));bar.setProgress(taken);
        bar.setProgressTintList(ColorStateList.valueOf(GREEN));
        parent.addView(bar,MATCH_PARENT,dp(16));
        label(parent,"Принято  "+taken+" / "+past,13,GREEN);
    }
    void start(JSONObject source){
        if(source!=null){model.pushPage();}
        else model.clearPage();
        model.kind=COURSE;model.id=0;
        init(new JSONObject());
    }
    private void init(JSONObject c){
        d.clear(); // выбранный источник хранится в parentKind
        if(model.parentKind.equals(MED))d.put("medicine",String.valueOf(model.parentId));
        if(model.parentKind.equals(VISIT) && model.id==0)d.put("visitId",String.valueOf(model.parentId));
        for(String key:new String[]{"medicine","unit","dose","times","start","frequency","gap","weekdays","duration","days","stock","end"})
            if(!c.isNull(key))d.put(key,value(c,key));
        if(!d.containsKey("medicine")&&!model.rows(MED).isEmpty())d.put("medicine",model.rows(MED).get(0).optString("id"));
        d.putIfAbsent("type",array(R.array.med_types)[0]);
        d.putIfAbsent("times","08:00");
        d.putIfAbsent("start",(state.tab==HomeViewModel.Tab.JOURNAL?state.day:LocalDate.now(ZONE)).toString());
        d.putIfAbsent("frequency","daily");d.putIfAbsent("duration","days");
        d.putIfAbsent("days","7");d.putIfAbsent("gap","2");
        setStep("dose");
    }
    private void setStep(String step){
        model.form=step;model.error=0;
        host.getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(host.getWindow().getDecorView().getWindowToken(),0);
        display.run();
    }
    void render(LinearLayout parent,Runnable back,Runnable notifications){
        box=parent;item=model.current();notifyUser=notifications;
        if(model.form.isEmpty()){card();return;}
        int step=model.form.equals("dose")?0:model.form.equals("times")?1:2;
        label(box,array(R.array.course_steps)[step],23,LIGHT).setGravity(Gravity.CENTER);
        LinearLayout strip=group(box,0,false);
        for(int i=0;i<3;i++){
            View part=new View(host);part.setBackgroundColor(i<=step?GREEN:0xff373d48);strip.addView(part);weight(part,dp(4),2);
        }
        if(step==0)doseStep();else if(step==1)timesStep();else periodStep();
        LinearLayout buttons=group(box,0,false);
        weight(button(buttons,R.string.course_prev,false,back),WRAP_CONTENT,3);
        weight(button(buttons,step==2?R.string.course_save:R.string.course_next,true,()->{
            if(step==0){
                if(get("medicine").isEmpty() && get("name").trim().isEmpty()){fieldError("name",R.string.required);return;}
                if(!positive("dose")){fieldError("dose",R.string.invalid_dose);return;}
                setStep("times");
            }else if(step==1)setStep("period");
            else save();
        }),WRAP_CONTENT,3);
    }
    private boolean positive(String key){
        String v=get(key).replace(',','.');
        return v.matches("[0-9]{1,8}([.][0-9]{1,2})?")&&Double.parseDouble(v)>0;
    }
    private void fieldError(String key,int message){
        EditText field=box.findViewWithTag(key);
        if(field==null){error(message);return;}
        showFieldError(field,message);
        field.requestFocus();
    }
    private void input(String key,int hint,int max,boolean number){
        label(box,str(hint),14,GREY).setPadding(0,dp(14),0,dp(5));
        EditText field=new EditText(host);
        field.setTag(key);
        field.setBackgroundResource(R.drawable.field);field.setPadding(dp(14),dp(12),dp(14),dp(12));
        field.setTextSize(16);field.setMinHeight(dp(52));field.setSingleLine(max<200);
        field.setHint(hint);field.setContentDescription(str(hint));field.setTextColor(LIGHT);field.setHintTextColor(GREY);
        if(number)field.setInputType(InputType.TYPE_CLASS_NUMBER|(max==11?InputType.TYPE_NUMBER_FLAG_DECIMAL:0));
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        field.setText(get(key));field.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable e){d.put(key,e.toString());}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
        });
        box.addView(field,MATCH_PARENT,WRAP_CONTENT);
    }
    private void choice(int title,String text,Runnable click){
        TextView b=button(box,title,false,click);
        b.setText(str(R.string.course_option,str(title),text));
        b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
    }
    private void pick(String key,int title,String[] keys,String[] names){
        int index=Arrays.asList(keys).indexOf(get(key));
        if(index<0){d.put(key,keys[0]);index=0;}
        choice(title,names[index],()->new AlertDialog.Builder(host).setTitle(title).setItems(names,(a,i)->set(key,keys[i])).show());
    }
    private void doseStep(){
        List<JSONObject> meds=model.rows(MED);
        String[] names=new String[meds.size()+1],ids=new String[names.length];
        names[0]="+  "+str(R.string.new_med);ids[0]="";
        String type=get("type");
        for(int i=1;i<ids.length;i++){
            JSONObject m=meds.get(i-1);
            names[i]=value(m,"name")+" · "+value(m,"type");ids[i]=value(m,"id");
            if(ids[i].equals(get("medicine")))type=value(m,"type");
        }
        ImageView art=new ImageView(host);art.setImageResource(R.drawable.course_pill);
        box.addView(art,MATCH_PARENT,dp(74));
        if(item.optInt("past")==0)pick("medicine",R.string.medicine,ids,names);
        else label(box,value(item,"name")+" · "+type,18,GREEN);
        if(get("medicine").isEmpty()){
            input("name",R.string.drug_name,100,false);
            String[] types=array(R.array.med_types);pick("type",R.string.drug_type,types,types);
            input("description",R.string.description,2000,false);
        }
        input("dose",R.string.dose,11,true);
        String[] units=new RecordPage(host,state,auth,display).units(type);
        pick("unit",R.string.unit,units,units);
        if(d.containsKey("visitId"))input("note",R.string.instructions,2000,false);
    }
    private void timesStep(){
        List<String> times=new ArrayList<>(Arrays.asList(get("times").split(",")));
        label(box,"Время по Москве",14,GREY).setPadding(0,dp(18),0,0);
        for(String t:times){
            LinearLayout row=group(box,0,false);
            TextView time=button(row,R.string.clock,false,()->clock(times,t));
            time.setText(str(R.string.course_clock,times.indexOf(t)+1,t));
            weight(time,WRAP_CONTENT,2);
            if(times.size()>1){
                TextView remove=button(row,R.string.delete,false,()->{times.remove(t);set("times",String.join(",",times));});
                remove.setContentDescription("Удалить "+t);remove.setText("−");remove.setTextColor(ORANGE);
                remove.setLayoutParams(new LinearLayout.LayoutParams(dp(52),dp(52)));
            }
        }
        if(times.size()<24)button(box,R.string.course_time,false,()->clock(times,null)).setTextColor(ORANGE);
        label(box,"Напоминание в момент события, если разрешены уведомления.",14,GREY).setPadding(0,dp(14),0,dp(14));
    }
    private void clock(List<String> times,String old){
        LocalTime at=old==null?LocalTime.parse(times.get(times.size()-1)).plusHours(4):LocalTime.parse(old);
        new TimePickerDialog(host,(p,h,m)->{
            String next=CLOCK.format(LocalTime.of(h,m));
            if(next.equals(old))return;
            if(times.contains(next)){error(R.string.course_times_error);return;}
            times.remove(old);times.add(next);Collections.sort(times);set("times",String.join(",",times));
        },at.getHour(),at.getMinute(),true).show();
    }
    private void date(String key,int title){
        LocalDate at=LocalDate.parse(get(key));
        choice(title,DATE.format(at),()->new DatePickerDialog(host,(p,y,m,day)->set(key,LocalDate.of(y,m+1,day).toString()),
            at.getYear(),at.getMonthValue()-1,at.getDayOfMonth()).show());
    }
    private void periodStep(){
        pick("frequency",R.string.course_period,FREQ,array(R.array.course_frequency));
        if(get("frequency").equals("interval"))input("gap",R.string.course_gap,5,true);
        if(get("frequency").equals("weekdays")){
            LinearLayout days=group(box,0,false);
            Set<String> selected=new TreeSet<>(Arrays.asList(get("weekdays").split(",")));selected.remove("");
            for(int i=0;i<7;i++){
                String key=String.valueOf(i+1);
                TextView t=label(days,WEEK[i],14,selected.contains(key)?0xff11392f:LIGHT);
                t.setGravity(Gravity.CENTER);t.setBackgroundResource(selected.contains(key)?R.drawable.picked:R.drawable.orb);
                weight(t,dp(48),1);
                t.setOnClickListener(v->{if(!selected.add(key))selected.remove(key);set("weekdays",String.join(",",selected));});
            }
        }
        date("start",R.string.course_start);
        pick("duration",R.string.course_end,LIMIT,array(R.array.course_duration));
        switch(get("duration")){
            case "days" -> input("days",R.string.course_days,5,true);
            case "date" -> {d.putIfAbsent("end",LocalDate.parse(get("start")).plusDays(6).toString());date("end",R.string.course_last);}
            case "stock" -> {
                input("stock",R.string.course_stock,11,true);
                label(box,"В единицах дозы («"+get("unit")+"»). Списывается только после отметки «Принято».",14,GREY);
            }
        }
        if(model.id!=0)label(box,"Изменятся только будущие приёмы. Сохранение возобновит завершённый курс, если есть будущие даты.",14,GREY);
    }
    private boolean count(String k){return get(k).matches("[0-9]{1,5}") && Integer.parseInt(get(k))>0 && Integer.parseInt(get(k))<=36500;}
    private void save(){
        Map<String,String> request=command("course");
        for(String k:new String[]{"medicine","visitId","note","unit","dose","times","start","frequency","duration"})
            if(!get(k).isEmpty())request.put(k,get(k));
        if(get("medicine").isEmpty())for(String k:new String[]{"name","description","type"})request.put(k,get(k).trim());
        request.put("dose",get("dose").replace(',','.'));
        LocalDate start=LocalDate.parse(get("start")),end=null;
        if(get("frequency").equals("interval")){
            if(!count("gap")){fieldError("gap",R.string.course_error);return;}
            request.put("gap",get("gap"));
        }
        switch(get("duration")){
            case "stock" -> {
                if(!positive("stock")||Double.parseDouble(get("stock").replace(',','.'))<Double.parseDouble(request.get("dose"))){fieldError("stock",R.string.course_error);return;}
                request.put("stock",get("stock").replace(',','.'));
            }
            case "days" -> {
                if(!count("days")){fieldError("days",R.string.course_error);return;}
                request.put("days",get("days"));end=start.plusDays(Integer.parseInt(get("days"))-1);
            }
            case "date" -> {
                end=LocalDate.parse(get("end"));if(end.isBefore(start)){error(R.string.course_error);return;}
                request.put("end",get("end"));
            }
        }
        if(get("frequency").equals("weekdays")){
            boolean any=false;
            for(int i=0;i<7 && (end==null||!start.plusDays(i).isAfter(end));i++)
                any|=get("weekdays").contains(""+start.plusDays(i).getDayOfWeek().getValue());
            if(!any){error(R.string.course_error);return;}
            request.put("weekdays",get("weekdays"));
        }
        notifyUser.run();model.send(auth.token(),request,state);
    }
    private Map<String,String> command(String action){
        Map<String,String> req=new HashMap<>();req.put("action",action);
        if(model.id!=0)req.put("id",String.valueOf(model.id));
        return req;
    }
    private void confirm(String action,int title,int note){
        new AlertDialog.Builder(host).setTitle(title).setMessage(note).setNegativeButton(R.string.cancel,null)
            .setPositiveButton(title,(a,i)->model.send(auth.token(),command(action),state)).show();
    }
    private void card(){
        label(box,str(R.string.course_card),22,LIGHT);
        LinearLayout top=group(box,R.drawable.panel,true);top.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView art=new ImageView(host);art.setImageResource(R.drawable.course_pill);top.addView(art,dp(70),dp(68));
        label(top,done(item)?"Курс завершён":"Активный курс",14,done(item)?GREY:GREEN);
        label(top,value(item,"name"),22,LIGHT);
        label(top,value(item,"type")+"  ·  "+dose(item),16,ORANGE);
        progress(top,item);
        LinearLayout schedule=group(box,R.drawable.field,true);
        label(schedule,"Расписание  ·  МСК",14,GREY);
        label(schedule,value(item,"times").replace(",","    "),19,LIGHT);
        String rule="Каждый день";
        if(!item.isNull("gap"))rule="Интервал в днях · "+value(item,"gap");
        if(!item.isNull("weekdays")){
            List<String> days=new ArrayList<>();
            for(String n:value(item,"weekdays").split(","))days.add(WEEK[Integer.parseInt(n)-1]);
            rule=String.join(" · ",days);
        }
        label(schedule,rule,16,GREEN);
        label(schedule,dates(item),16,LIGHT);
        if(!item.isNull("days"))label(schedule,"Дней в курсе · "+value(item,"days"),14,GREY);
        if(!item.isNull("stock"))label(schedule,"Осталось · "+value(item,"remaining")+" из "+value(item,"stock")+" "+value(item,"unit"),15,ORANGE);
        if(!item.isNull("visit")){
            row(box,VISIT,model.find(VISIT,item.optLong("visit")),false);
            label(box,value(item,"instructions"),15,GREY);
        }
        for(JSONObject event:model.rows(INTAKE))if(event.optLong("course")==model.id && status(event)==R.string.planned){
            row(box,INTAKE,event,false);break;
        }
        button(box,R.string.edit,false,()->init(item));
        if(!done(item))button(box,R.string.course_finish,true,()->confirm("finishCourse",R.string.course_finish,R.string.course_finished));
        button(box,R.string.delete,false,()->confirm("deleteCourse",R.string.delete,R.string.course_remove)).setTextColor(ORANGE);
    }
}
