package ru.practice.medcard;

import android.view.*;
import android.widget.*;
import android.app.AlertDialog;
import org.json.JSONObject;
import java.time.*;
import java.util.*;
import static ru.practice.medcard.RecordsModel.*;
import static ru.practice.medcard.HomeViewModel.Tab;

/** Записи журнала, справочник средств и история визитов. */
final class RecordLists extends RecordUi {
    RecordLists(MainActivity host,HomeViewModel state,AuthViewModel auth,Runnable display) {
        super(host,state,auth,display);
    }

    void render(FrameLayout page) {
        LinearLayout rows=page.findViewById(R.id.rows);
        rows.removeAllViews();
        if(model.error!=0 || !model.ready()) {
            label(rows,str(model.error!=0?model.error:R.string.loading_records),16,GREY);
            if(!model.busy) button(rows,R.string.retry,false,()->model.send(auth.token(),null,state));
        } else if(state.tab==Tab.JOURNAL) journal(rows);
        else if(state.tab==Tab.MEDS && state.courses)new CoursePage(this).list(rows);
        else if(state.tab==Tab.MEDS) medicines(rows);
        else {
            List<JSONObject> visits=model.rows(VISIT);
            if(state.history!=state.doctors.reverse) Collections.reverse(visits);
            for(JSONObject visit:visits) if(state.doctors.matches(visit,false) && history(visit)==state.history) row(rows,VISIT,visit,false);
        }
        if(rows.getChildCount()==0 && (state.tab==Tab.MEDS && (!state.courses?state.drugs.active():!state.courseQuery.isEmpty()) || state.tab==Tab.VISITS && state.doctors.active()))
            label(rows,str(R.string.no_matches),16,GREY);
        boolean empty=rows.getChildCount()==0;
        rows.setVisibility(empty?View.GONE:View.VISIBLE);
        page.findViewById(R.id.placeholder).setVisibility(empty?View.VISIBLE:View.GONE);
        if(page.getChildCount()==1 && model.ready() && model.error==0) plus(page);
    }

    private void journal(LinearLayout rows) {
        int count=unreviewed().size();
        if(count>0)button(rows,R.string.review_title,false,()->{
            model.clearPage();model.kind=REVIEW;display.run();
        }).setText(str(R.string.review_count,count));
        List<JSONObject> events=model.rows(VISIT);
        events.addAll(model.rows(INTAKE));
        events.sort(Comparator.comparing(RecordsModel::when));
        for(JSONObject item:events)
            if(when(item).toLocalDate().equals(state.day))
            row(rows,item.has("medicine")?INTAKE:VISIT,item,true);
    }

    private void medicines(LinearLayout rows) {
        Set<Long> active=new HashSet<>(), done=new HashSet<>();
        for(JSONObject item:model.rows(INTAKE)) {
            (status(item)==R.string.planned?active:done).add(item.optLong("medicine"));
        }
        List<JSONObject> drugs=model.rows(MED);
        drugs.sort(Comparator.comparing(m->m.optString("name"),String.CASE_INSENSITIVE_ORDER));
        if(state.drugs.reverse) Collections.reverse(drugs);
        for(JSONObject item:drugs) {
            if(!state.drugs.matches(item,true)) continue;
            long key=item.optLong("id");
            if(state.all || (state.completed?done.contains(key) && !active.contains(key):active.contains(key)))
                row(rows,MED,item,false);
        }
    }

    private void plus(FrameLayout page) {
        TextView add=new TextView(host);
        add.setText("+");
        add.setGravity(Gravity.CENTER);
        add.setTextSize(30);
        add.setTextColor(0xFF241711);
        add.setContentDescription(str(R.string.add));
        add.setBackgroundResource(R.drawable.add_button);
        add.setElevation(dp(6));
        add.setFocusable(true);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(56),dp(56),Gravity.BOTTOM|Gravity.END);
        lp.setMargins(0,0,dp(18),dp(16));
        page.addView(add,lp);
        add.setOnClickListener(v -> {
            if(state.tab==Tab.JOURNAL) {
                String[] options={str(R.string.plan),str(R.string.new_visit),str(R.string.new_med),str(R.string.new_course)};
                new AlertDialog.Builder(host).setItems(options,(dialog,i)->{
                    if(i==0) chooseMedicine();
                    else if(i==3)new CoursePage(this).start(null);
                    else create(i==1?VISIT:MED);
                }).show();
            } else if(state.tab==Tab.MEDS && state.courses)new CoursePage(this).start(null);
            else create(state.tab==Tab.MEDS?MED:VISIT);
        });
    }

    private void chooseMedicine() {
        List<JSONObject> meds=model.rows(MED);
        if(meds.isEmpty()) {
            Toast.makeText(host,R.string.first_med,Toast.LENGTH_LONG).show();
            create(MED);
            return;
        }
        String[] names=new String[meds.size()];
        for(int i=0;i<names.length;i++) names[i]=str(R.string.time_label,meds.get(i).optString("name"),meds.get(i).optString("type"));
        new AlertDialog.Builder(host).setTitle(R.string.medicine).setItems(names,(dialog,i)->{
            model.clearPage();
            model.kind=MED;
            model.id=meds.get(i).optLong("id");
            model.form="schedule";
            display.run();
        }).show();
    }

    private void create(String kind) {
        model.clearPage();
        model.kind=kind;
        model.form=kind.equals(MED)?"medicine":"visit";
        display.run();
    }
}
