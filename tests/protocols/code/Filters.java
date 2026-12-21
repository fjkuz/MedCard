package ru.practice.medcard;

import android.app.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.json.JSONObject;
import static ru.practice.medcard.RecordsModel.*;

/** Независимые параметры списков и отчёта. */
final class Filters {
    String query="", choice="";
    LocalDate from,to;
    boolean reverse;
    void reset(){query=choice=""; from=to=null; reverse=false;}
    boolean active(){return !query.isEmpty() || !choice.isEmpty() || from!=null || to!=null || reverse;}
    boolean range(JSONObject item) {
        LocalDate day=when(item).toLocalDate();
        return (from==null || !day.isBefore(from)) && (to==null || !day.isAfter(to));
    }
    boolean matches(JSONObject obj,boolean meds){
        String text=meds?obj.optString("name"):obj.optString("specialist")+" "+obj.optString("institution");
        return text.toLowerCase(Locale.ROOT).contains(query) && (meds||range(obj))
            && (choice.isEmpty()||choice.equals(obj.optString(meds?"type":"status")));
    }
    void dialog(RecordUi ui,String kind,Runnable refresh){
        MainActivity host=ui.host;
        boolean meds=MED.equals(kind), stats=INTAKE.equals(kind);
        LinearLayout box=new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(20),0,ui.dp(20),0);
        EditText search=new EditText(host);
        search.setHint(meds?R.string.drug_name:R.string.find_visit);
        search.setText(query);
        search.setSingleLine();
        if(!stats) box.addView(search);
        List<String> keys=new ArrayList<>(),names=new ArrayList<>();
        keys.add("");names.add(ui.str(stats?R.string.any_drug:meds?R.string.any_type:R.string.any_status));
        if(stats){
            for(JSONObject m:ui.model.rows(MED)){
                keys.add(m.optString("id")); names.add(m.optString("name")+" · "+m.optString("type"));
            }
        }else if(meds){
            for(String t:host.getResources().getStringArray(R.array.med_types)){names.add(t);keys.add(t);}
        }else{
            keys.addAll(Arrays.asList("planned","attended","missed","moved"));
            for(int id:new int[]{R.string.planned,R.string.attended,R.string.missed,R.string.moved})names.add(ui.str(id));
        }
        Spinner spinner=new Spinner(host);
        spinner.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,names));
        spinner.setSelection(Math.max(0,keys.indexOf(choice)));
        box.addView(spinner,-1,ui.dp(52));
        LocalDate[] dates={from,to};
        if(!meds) for(int i=0;i<2;i++) date(ui,box,dates,i);
        CheckBox sort=new CheckBox(host);
        sort.setText(meds?R.string.reverse_name:R.string.reverse_time);
        sort.setChecked(reverse);
        if(!stats) box.addView(sort);
        ScrollView scroll=new ScrollView(host); scroll.addView(box);
        AlertDialog d=new AlertDialog.Builder(host).setTitle(stats?R.string.report_filter:R.string.filters)
            .setView(scroll).setNegativeButton(R.string.cancel,null).setNeutralButton(R.string.reset_filter,(v,k)->{reset();refresh.run();})
            .setPositiveButton(R.string.apply,null).show();
        d.getButton(-1).setOnClickListener(v->{
            if(dates[0]!=null && dates[1]!=null && dates[0].isAfter(dates[1])){
                Toast.makeText(host,R.string.date_error,Toast.LENGTH_SHORT).show();return;
            }
            from=dates[0];to=dates[1];choice=keys.get(spinner.getSelectedItemPosition());
            query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            reverse=sort.isChecked();d.dismiss();refresh.run();
        });
    }
    private void date(RecordUi ui,LinearLayout box,LocalDate[] days,int i){
        Button b=new Button(ui.host);box.addView(b);
        String prefix=ui.str(i==0?R.string.start_day:R.string.end_day);
        b.setText(days[i]==null?prefix:prefix+" · "+days[i]);
        b.setOnClickListener(v->{
            LocalDate date=days[i]==null?LocalDate.now(ZONE):days[i];
            new DatePickerDialog(ui.host,(p,y,m,d)->{
                days[i]=LocalDate.of(y,m+1,d);b.setText(prefix+" · "+days[i]);
            },date.getYear(),date.getMonthValue()-1,date.getDayOfMonth()).show();
        });
    }
}
