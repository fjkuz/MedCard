package ru.practice.medcard;

import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.lifecycle.ViewModelProvider;
import java.io.FileOutputStream;
import java.time.LocalDate;
import static ru.practice.medcard.HomeViewModel.Tab;

/** Изолированный тест навигации. Выполняется только из отдельного androidTest APK. */
public class NavigationTest extends Instrumentation {
    private MainActivity activity;
    private HomeViewModel state;
    private AuthViewModel auth;
    private volatile Throwable problem;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    private void ui(Runnable action) {
        runOnMainSync(() -> {
            try { action.run(); } catch (Throwable t) { problem = t; }
        });
        if (problem != null) throw new AssertionError(problem);
        waitForIdleSync();
    }

    private void check(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
    }

    private void click(int id) {
        ui(() -> check(activity.findViewById(id).performClick(), "click " + id));
    }

    private void tab(Tab tab) {
        ui(() -> {
            LinearLayout bar = activity.findViewById(R.id.navigation);
            check(bar.getChildCount() == 4,"4 tabs");
            bar.getChildAt(tab.ordinal()).performClick();
            check(state.tab == tab && bar.getChildAt(tab.ordinal()).isSelected(),tab.name());
        });
    }

    private void capture(String name) throws Exception {
        Thread.sleep(450);
        Bitmap frame = getUiAutomation().takeScreenshot();
        try (FileOutputStream stream = getTargetContext().openFileOutput(name+".png",0)) {
            frame.compress(Bitmap.CompressFormat.PNG,100,stream);
        }
        frame.recycle();
    }

    private void login(String user) throws Exception {
        var field = AuthViewModel.class.getDeclaredField("repository");
        field.setAccessible(true);
        var repo = (AuthRepository)field.get(auth);
        ui(() -> { repo.account = user; auth.result.setValue(0); });
    }


    private View find(View view,String text) {
        if(text.contentEquals(String.valueOf(view.getContentDescription()))) return view;
        if(view.isClickable() && view instanceof TextView && text.contentEquals(((TextView)view).getText())) return view;
        if(view instanceof android.view.ViewGroup g) for(int i=0;i<g.getChildCount();i++) {
            View found=find(g.getChildAt(i),text);
            if(found!=null) return found;
        }
        return null;
    }

    private View findLabel(View view,String text) {
        if(view instanceof TextView && text.contentEquals(((TextView)view).getText())) return view;
        if(view instanceof android.view.ViewGroup g) for(int i=0;i<g.getChildCount();i++) {
            View found=findLabel(g.getChildAt(i),text);
            if(found!=null) return found;
        }
        return null;
    }

    private void press(int label) {
        ui(()->{
            String name=activity.getString(label);
            View view=find(activity.findViewById(android.R.id.content),name);
            check(view!=null && view.performClick(),name);
        });
    }

    private void enter(int hint,String value) {
        ui(()->((EditText)find(activity.findViewById(android.R.id.content),activity.getString(hint))).setText(value));
    }

    private void settle() throws Exception {
        for(int i=0;i<120;i++) {
            Thread.sleep(150);
            waitForIdleSync();
            if(!auth.busy && !state.records.busy) break;
        }
        check(!auth.busy && !state.records.busy && state.records.ready() && state.records.error==0,
                "load/save "+state.records.error);
    }

    private void returnToToday(){
        if(!state.expanded)click(R.id.month);
        click(R.id.previous);
        LocalDate today=LocalDate.now(RecordsModel.ZONE);
        ui(()->{
            LinearLayout grid=activity.findViewById(R.id.calendar);
            int index=today.withDayOfMonth(1).getDayOfWeek().getValue()-1+today.getDayOfMonth()-1;
            ((LinearLayout)grid.getChildAt(1+index/7))
                .getChildAt(index%7).performClick();
        });
        check(state.day.equals(today) && !state.expanded,"today");
    }

    private void passed(String id) { android.util.Log.i("MedCardQA", id + " PASS"); }

    private void testInvalidRegistration() throws Exception {
        ui(()->{
            ((EditText)activity.findViewById(R.id.displayName)).setText("Мария");
            ((EditText)activity.findViewById(R.id.login)).setText("ab");
        });
        click(R.id.submit);
        check(auth.result.getValue()==R.string.invalid_login, "short login");
        ui(()->{
            ((EditText)activity.findViewById(R.id.login)).setText("maria");
            ((EditText)activity.findViewById(R.id.password)).setText("1234567");
        });
        click(R.id.submit);
        check(auth.result.getValue()==R.string.invalid_pass,"short password");
        ui(()->((EditText)activity.findViewById(R.id.password)).setText("abcdefgh"));
        click(R.id.submit);
        check(auth.result.getValue()==R.string.mismatch,"different passwords");
        capture("mismatch");
        passed("NEG-01");
    }

    private void testSignInProgress(String username, String password) {
        ui(()->{
            ((EditText)activity.findViewById(R.id.login)).setText(username);
            ((EditText)activity.findViewById(R.id.password)).setText(password);
            TextView title=activity.findViewById(R.id.title);
            float sp=title.getTextSize()/activity.getResources().getDisplayMetrics().scaledDensity;
            check(Math.abs(sp-24f)<0.6,"title: "+sp);
            activity.findViewById(R.id.submit).performClick();
            check(activity.findViewById(R.id.authProgress).getVisibility()==View.VISIBLE,"progress during login");
        });
    }

    private void testInvalidDose() throws Exception {
        enter(R.string.dose,"0");
        press(R.string.course_next);
        ui(()->{
            View root=activity.findViewById(android.R.id.content);
            EditText field=(EditText)find(root,activity.getString(R.string.dose));
            check(field!=null && root.findViewWithTag(field)!=null && root.findViewWithTag(field).isShown(),"zero dose inline error");
        });
        capture("zero-dose");
        passed("NEG-02");
    }

    private void testMedicineFilter(){
        state.drugs.query="missing";
        tab(Tab.MEDS);
        check(findLabel(activity.findViewById(R.id.page),activity.getString(R.string.no_matches))!=null,"filter");
        state.drugs.reset();
        passed("FILTER-01");
    }

    private void testStatistics(){
        check(findLabel(activity.findViewById(R.id.page),activity.getString(R.string.rate,0))!=null,"rate after skip");
        passed("STAT-01");
    }

    private void exerciseRecords() throws Exception {
        click(R.id.toggle);
        capture("register");
        testInvalidRegistration();
        String password=java.util.UUID.randomUUID().toString();
        ui(()->{
            ((EditText)activity.findViewById(R.id.displayName)).setText("Мария");
            ((EditText)activity.findViewById(R.id.login)).setText("test"+java.util.UUID.randomUUID().toString().replaceAll("[^a-f]",""));
            ((EditText)activity.findViewById(R.id.password)).setText(password);
            ((EditText)activity.findViewById(R.id.repeat)).setText(password);
        });
        click(R.id.submit);
        settle();
        String username=auth.account();
        tab(Tab.SETTINGS);
        capture("settings");
        ui(()->auth.submit("","","",""));
        for(int i=0;i<100 && auth.busy;i++)Thread.sleep(150);
        waitForIdleSync();
        check(auth.account()==null,"signed out");
        capture("login");
        testSignInProgress(username,password);
        settle();
        check(username.equals(auth.account()),"real login");
        check(activity.findViewById(R.id.authProgress)==null,"finished login");
        passed("IT-01");
        click(R.id.month);
        click(R.id.next);
        returnToToday();
        tab(Tab.MEDS);
        capture("meds");
        press(R.string.add);
        enter(R.string.drug_name,"Пример");
        enter(R.string.description,"Пробная запись");
        press(R.string.save);
        settle();
        press(R.string.edit);
        enter(R.string.drug_name,"Пример 1");
        capture("medicine-form");
        press(R.string.save);
        settle();
        check(state.records.current().optString("name").equals("Пример 1"),"saved medicine");
        passed("IT-02");
        capture("medicine-card");
        press(R.string.plan);
        enter(R.string.dose,"1");
        press(R.string.save);
        settle();
        capture("intake");
        press(R.string.take);
        settle();
        check(state.records.current().optString("status").equals("taken"),"intake status");
        passed("IT-03");
        click(R.id.recordBack);
        tab(Tab.VISITS);
        capture("visits");
        press(R.string.add);
        enter(R.string.specialist,"Терапевт");
        enter(R.string.institution,"Поликлиника");
        enter(R.string.reason,"Плановый осмотр");
        capture("visit-form");
        press(R.string.save);
        settle();
        press(R.string.edit);
        enter(R.string.note,"Кабинет 12");
        press(R.string.save);
        settle();
        capture("visit-card");
        press(R.string.attended);
        settle();
        check(state.records.current().optString("status").equals("attended"),"visit status");
        passed("IT-04");
        click(R.id.recordBack);
        tab(Tab.JOURNAL);
        capture("journal-data");
        ui(()->{
            LinearLayout rows=activity.findViewById(R.id.rows);
            check(rows.getChildCount()==2,"day events");
            View name=findLabel(rows,"Пример 1");
            check(name!=null,"medicine in journal");
            while(!name.isClickable()) name=(View)name.getParent();
            name.performClick();
        });
        check(state.records.kind.equals("intakes"),"journal detail");
        press(R.string.open_course);
        check(state.records.kind.equals("courses"),"intake course");
        click(R.id.recordBack);
        press(R.string.open_med);
        click(R.id.recordBack);
        check(state.records.kind.equals("intakes"),"intake return");
        press(R.string.skip);
        settle();
        check(state.records.current().optString("status").equals("missed"),"missed");
        click(R.id.recordBack);
        tab(Tab.MEDS);
        testMedicineFilter();
        tab(Tab.SETTINGS);
        click(R.id.stats);
        capture("report");
        testStatistics();
        click(R.id.back);
        click(R.id.profile);
        capture("account");
        check(findLabel(activity.findViewById(R.id.page),"Мария")!=null,"name");
        click(R.id.back);
        tab(Tab.MEDS);
        press(R.string.courses);
        press(R.string.add);
        testInvalidDose();
        enter(R.string.dose,"1");
        ui(()->state.records.draft.put("start",LocalDate.now(RecordsModel.ZONE).minusDays(2).toString()));
        capture("course-dose");
        press(R.string.course_next);
        capture("course-times");
        press(R.string.course_next);
        enter(R.string.course_days,"10");
        capture("course-period");
        click(R.id.recordBack);
        press(R.string.course_next);
        check("10".equals(state.records.draft.get("days")),"draft");
        press(R.string.course_save);
        settle();
        check(state.records.current().optInt("total")==10,"daily course");
        passed("IT-05");
        capture("course-card");
        press(R.string.edit);
        enter(R.string.dose,"2");
        press(R.string.course_next);
        press(R.string.course_next);
        press(R.string.course_save);
        settle();
        check(state.records.current().optInt("dose")==2,"changed dose");
        click(R.id.recordBack);
        capture("course-list");
        View tile=findLabel(activity.findViewById(R.id.rows),"Пример 1");
        check(tile!=null && tile.getHeight()>0 && tile.isShown(),"visible course tile");
        ui(()->{View v=tile;while(!v.isClickable())v=(View)v.getParent();v.performClick();});
        check(state.records.kind.equals("courses"),"course tile open");
        sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
        waitForIdleSync();
        check(state.courses && activity.findViewById(R.id.rows).getVisibility()==View.VISIBLE,"course list");
        tab(Tab.JOURNAL);
        ui(()->{state.records.reviewOnLoad=true;state.records.send(auth.token(),null,state);});
        settle();
        check(RecordsModel.REVIEW.equals(state.records.kind),"review on load");
        capture("review");
        press(R.string.review_later);
        check(state.records.kind.isEmpty(),"review later");
        ui(()->{state.records.reviewOnLoad=true;state.records.send(auth.token(),null,state);});
        settle();
        press(R.string.review_taken);
        settle();
        check(RecordsModel.REVIEW.equals(state.records.kind),"next review");
        for(int i=0;i<3 && RecordsModel.REVIEW.equals(state.records.kind);i++){
            press(R.string.review_skip);
            settle();
        }
        check(state.records.kind.isEmpty() && state.tab==Tab.JOURNAL,"review done");
        ui(()->{state.records.reviewOnLoad=true;state.records.send(auth.token(),null,state);});
        settle();
        check(state.records.kind.isEmpty(),"no duplicate review");
        passed("IT-06");
    }

    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            activity = (MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            ui(() -> {
                auth = new ViewModelProvider(activity).get(AuthViewModel.class);
                state = new ViewModelProvider(activity).get(HomeViewModel.class);
            });
            click(R.id.toggle);
            check(auth.registering,"registration");
            ui(() -> activity.getOnBackPressedDispatcher().onBackPressed());
            check(!auth.registering,"login");
            if ("http://10.0.2.2:18765".equals(BuildConfig.API)) {
                exerciseRecords();
                report.putString("result","RECORDS PASS");
                finish(-1,report);
                return;
            }
            int result=new AuthRepository().submit(false,"probe"+java.util.UUID.randomUUID().toString().replaceAll("[^a-f]",""),java.util.UUID.randomUUID().toString(),"");
            check(result==R.string.wrong,"cloud login response "+(result==0?"unexpected success":activity.getString(result)));
            report.putString("cloud","LOGIN HTTP 401 OK");
            login("demo");
            check(state.tab == Tab.JOURNAL,"journal");
            capture("journal");
            click(R.id.month);
            capture("month");
            click(R.id.next);
            check(state.day.equals(LocalDate.now(RecordsModel.ZONE).plusMonths(1)),"next month");
            ui(() -> {
                LinearLayout grid = activity.findViewById(R.id.calendar);
                ((LinearLayout)grid.getChildAt(2)).getChildAt(3).performClick();
            });
            check(!state.expanded,"collapse");
            LocalDate chosen = state.day;
            tab(Tab.MEDS);
            capture("meds");
            click(R.id.second);
            tab(Tab.VISITS);
            capture("visits");
            click(R.id.second);
            ActivityMonitor monitor = addMonitor(MainActivity.class.getName(),null,false);
            ui(() -> activity.recreate());
            activity = (MainActivity)waitForMonitorWithTimeout(monitor,6000);
            check(activity != null,"recreation");
            waitForIdleSync();
            check(activity.findViewById(R.id.second).isSelected(),"restored after recreation");
            tab(Tab.SETTINGS);
            capture("settings");
            click(R.id.profile);
            check(state.detail==R.string.profile,"account");
            click(R.id.back);
            click(R.id.stats);
            check(state.detail==R.string.stats,"stats");
            ui(() -> activity.getOnBackPressedDispatcher().onBackPressed());
            check(state.detail==0 && state.tab==Tab.SETTINGS,"settings back");
            tab(Tab.MEDS);
            check(activity.findViewById(R.id.second).isSelected(),"courses filter");
            tab(Tab.VISITS);
            check(activity.findViewById(R.id.second).isSelected(),"visits filter");
            ui(() -> activity.getOnBackPressedDispatcher().onBackPressed());
            check(state.tab==Tab.JOURNAL && state.day.equals(chosen),"restore date");
            returnToToday();
            login(null);
            check(activity.findViewById(R.id.login)!=null && !state.completed && !state.history,"reset");
            report.putString("result","PASS");
            finish(-1,report);
        } catch (Throwable t) {
            report.putString("failure",android.util.Log.getStackTraceString(t));
            finish(0,report);
        }
    }
}
