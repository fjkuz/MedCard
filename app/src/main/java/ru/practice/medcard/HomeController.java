package ru.practice.medcard;

import android.graphics.Color;
import android.view.*;
import android.widget.*;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.ViewCompat;
import static ru.practice.medcard.HomeViewModel.Tab;
import static android.view.ViewGroup.LayoutParams.*;

//Основные разделы авторизованного пользователя и переходы между ними
final class HomeController {
    private final MainActivity host;
    private final HomeViewModel state;
    private final AuthViewModel auth;
    private final FrameLayout page;
    private final RecordLists lists;
    private final androidx.lifecycle.Observer<Integer> changes = ticket -> changed();
    private final LinearLayout navigation;
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (!state.records.kind.isEmpty()) leaveRecord();
            else if (state.detail != 0) select(Tab.SETTINGS);
            else if (state.tab != Tab.JOURNAL) select(Tab.JOURNAL);
            else {
                state.expanded = false;
                display();
            }
        }
    };
    // Инициализирует главный экран, подписывается на обновления данных и загружает записи пользователя.
    HomeController(MainActivity host, HomeViewModel state, AuthViewModel auth) {
        this.host = host;
        this.state = state;
        this.auth = auth;
        host.setContentView(R.layout.home);
        page = host.findViewById(R.id.page);
        navigation = host.findViewById(R.id.navigation);
        host.getOnBackPressedDispatcher().addCallback(host,back);
        lists=new RecordLists(host,state,auth,this::display);
        state.records.updates.observe(host,changes);
        display();
        if (!state.records.ready() && state.records.error==0) state.records.send(auth.token(),null,state);
    }
    // Открывает запись из уведомления и переводит пользователя к её дате и подробностям.
    void openNotification(){
        String key=host.getIntent().getAction();
        if(key==null || !state.records.ready() || state.records.saving) return;
        for(String kind:new String[]{RecordsModel.INTAKE,RecordsModel.VISIT}) {
            if(!key.startsWith(kind+":")) continue;
            host.getIntent().setAction(null);
            for(org.json.JSONObject row:state.records.rows(kind)){
                if(!key.equals(kind+":"+row.optLong("id")))continue;
                state.tab=Tab.JOURNAL;
                state.detail=0;
                state.day=RecordsModel.when(row).toLocalDate();
                state.records.clearPage();
                lists.open(kind,row);
                return;
            }
        }
    }
    // Обновляет записи при возвращении на главный экран, если сейчас не открыта другая форма.
    void refreshOnReturn(){
        RecordsModel m=state.records;
        if(!m.ready() || m.busy || auth.busy || state.detail!=0 || !m.kind.isEmpty())return;
        m.reviewOnLoad=true;
        m.send(auth.token(),null,state);
    }
    // Обрабатывает изменения модели записей: синхронизирует напоминания, проверяет пропуски и обновляет экран.
    private void changed() {
        // После успешной загрузки синхронизируем напоминания и проверяем записи, требующие внимания.
        if(state.records.ready() && !state.records.busy && state.records.error==0){
            ReminderReceiver.sync(host,state.records);
            openNotification();
            RecordsModel m=state.records;
            if(m.reviewOnLoad || m.kind.equals(RecordsModel.REVIEW)){
                m.reviewOnLoad=false;
                if(m.kind.isEmpty() && state.detail==0 && !lists.unreviewed().isEmpty()){
                    state.tab=Tab.JOURNAL;
                    m.kind=RecordsModel.REVIEW;
                }
                else if(m.kind.equals(RecordsModel.REVIEW) && lists.unreviewed().isEmpty()){
                    m.clearPage();
                    state.tab=Tab.JOURNAL;
                }
            }
        }
        // Отдельно обрабатываем истёкшую сессию и результат сохранения записи.
        if (state.records.error==R.string.expired) {
            auth.expired();
            return;
        }
        if (state.records.saved) {
            state.records.saved=false;
            Toast.makeText(host,R.string.saved_record,Toast.LENGTH_SHORT).show();
        }
        display();
    }
    // Выполняет возврат с экрана создания или редактирования записи, учитывая текущий шаг формы.
    private void leaveRecord() {
        RecordsModel m=state.records;
        if(m.saving) return;
        host.getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(page.getWindowToken(),0);
        if(m.form.equals("times") || m.form.equals("period")){
            m.form=m.form.equals("times")?"dose":"times";m.error=0;
        } else if (!m.form.isEmpty() && m.id!=0) {
            m.form="";
            m.draft.clear();
            m.error=0;
        }
        else if(!m.parentKind.isEmpty()) {
            m.popPage();
        }
        else m.clearPage();
        display();
    }
    // Освобождает ресурсы контроллера и удаляет подписки при закрытии главного экрана.
    void close() {
        ReminderReceiver.sync(host,null);
        state.records.updates.removeObserver(changes);
        back.remove();
        state.reset();
    }
    // Переключает раздел нижней навигации и отображает выбранный экран.
    private void select(Tab tab) {
        if (auth.busy) return;
        state.tab = tab;
        state.detail = 0;
        display();
    }
    // Формирует содержимое экрана в зависимости от выбранного раздела и состояния вложенной формы.
    private void display() {
        host.findViewById(R.id.cardProgress).setVisibility(state.records.busy || auth.busy ? View.VISIBLE : View.GONE);
        page.removeAllViews();
        boolean nested=!state.records.kind.isEmpty();
        navigation.setVisibility(nested?View.GONE:View.VISIBLE);
        // Если открыта вложенная форма записи, показываем её вместо основных разделов.
        if(nested) {
            new RecordPage(host,state,auth,this::display).render(page,this::leaveRecord);
            back.setEnabled(true);
            return;
        }
        navigation.removeAllViews();
        for (Tab tab : Tab.values()) addTab(tab);
        ViewCompat.setAccessibilityPaneTitle(page,host.getString(state.tab.label));
        // Выбираем содержимое страницы в соответствии с активной вкладкой.
        switch (state.tab) {
            case JOURNAL -> {
                inflate(R.layout.journal);
                empty(R.drawable.art_journal,R.string.no_intakes,R.string.journal_hint);
                new JournalCalendar(page,state,()->{
                    updateBack();
                    RecordsModel m=state.records;
                    if(m.ready() && !m.busy && m.error==0 && state.day.isAfter(java.time.LocalDate.now(RecordsModel.ZONE).plusDays(60))
                            && !state.day.equals(m.loadedDay) && !m.rows(RecordsModel.COURSE).isEmpty()){
                        m.send(auth.token(),null,state);
                    } else lists.render(page);
                });
            }
            case MEDS, VISITS -> records();
            case SETTINGS -> {
                if (state.detail == 0) settings();
                else detail(state.detail);
            }
        }
        updateBack();
    }
    // Определяет, должна ли кнопка «Назад» быть активна в текущем разделе.
    private void updateBack() {
        back.setEnabled(state.tab != Tab.JOURNAL || state.expanded);
    }
    // Добавляет указанный XML-макет в контейнер текущей страницы.
    private void inflate(int layout) {
        host.getLayoutInflater().inflate(layout,page,true);
    }
    // Создаёт элемент нижней навигации для одного раздела приложения.
    private void addTab(Tab tab) {
        boolean active = state.tab == tab;
        LinearLayout cell = new LinearLayout(host);
        cell.setGravity(android.view.Gravity.CENTER);
        cell.setMinimumHeight(dp(52));
        cell.setSelected(active);
        cell.setFocusable(true);
        cell.setContentDescription(host.getString(tab.label));
        cell.setOnClickListener(v -> select(tab));
        ImageView icon = new ImageView(host);
        icon.setImageResource(tab.icon);
        icon.setImageTintList(ColorStateList.valueOf(active ? 0xFFED3551 : 0xFF8994A6));
        cell.addView(icon,dp(23),dp(23));
        if (active) {
            cell.setBackgroundResource(R.drawable.navpill);
            TextView label = new TextView(host);
            label.setText(tab.label);
            label.setGravity(android.view.Gravity.CENTER);
            label.setTextColor(0xFFED677A);
            label.setTextSize(14);
            label.setPadding(dp(7),dp(5),0,dp(5));
            cell.setPadding(dp(8),0,dp(8),0);
            cell.addView(label,new LinearLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT));
        }
        navigation.addView(cell,new LinearLayout.LayoutParams(0,WRAP_CONTENT,active ? 2.45f : 1f));
    }
    // Переводит значение из dp в пиксели с учётом плотности экрана.
    private int dp(int value) {
        return Math.round(value * host.getResources().getDisplayMetrics().density);
    }
    // Возвращает текстовый элемент текущей страницы по его идентификатору.
    private TextView text(int id) { return page.findViewById(id); }
    // Заполняет блок пустого состояния изображением, заголовком и пояснением.
    private void empty(int art, int title, int note) {
        ((ImageView)page.findViewById(R.id.art)).setImageResource(art);
        text(R.id.heading).setText(title);
        text(R.id.explanation).setText(note);
    }
    // Настраивает экран лекарств или приёмов врача: переключатели, фильтры и список записей.
    private void records() {
        inflate(R.layout.records);
        text(R.id.listTitle).setText(state.tab.label);
        LinearLayout root=(LinearLayout)text(R.id.listTitle).getParent();
        boolean courses=state.tab==Tab.MEDS && state.courses;
        // Для раздела лекарств добавляется переключение между списком препаратов и курсами.
        if(state.tab==Tab.MEDS){
            LinearLayout tabs=lists.group(root,R.drawable.segment,false);
            tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
            for(int title:new int[]{R.string.meds,R.string.courses}){
                TextView part=lists.label(tabs,host.getString(title),16,RecordUi.LIGHT);
                part.setGravity(Gravity.CENTER);
                part.setLayoutParams(new LinearLayout.LayoutParams(0,dp(48),1));
                highlight(part,courses==(title==R.string.courses));
                part.setOnClickListener(v->{state.courses=title==R.string.courses;display();});
            }
            root.removeView(tabs);root.addView(tabs,1);
        }
        Filters current=state.tab==Tab.MEDS?state.drugs:state.doctors;
        TextView filters=lists.button(root,R.string.filters,false,()->
        {if(courses) new CoursePage(lists).search();else current.dialog(lists,state.tab==Tab.MEDS?RecordsModel.MED:RecordsModel.VISIT,this::display);});
        root.removeView(filters);
        root.addView(filters,state.tab==Tab.MEDS?2:1);
        if(courses?state.early||!state.courseQuery.isEmpty():current.active()) filters.setTextColor(RecordUi.GREEN);
        boolean meds = state.tab == Tab.MEDS;
        text(R.id.allMeds).setVisibility(meds&&!courses?View.VISIBLE:View.GONE);
        text(R.id.allMeds).setOnClickListener(v->{state.all=true; filter(true,false);});
        text(R.id.first).setText(meds ? R.string.active : R.string.upcoming);
        text(R.id.second).setText(meds ? R.string.done : R.string.history);
        text(R.id.first).setOnClickListener(v -> { if(meds) state.all=false; filter(meds,false); });
        text(R.id.second).setOnClickListener(v -> { if(meds) state.all=false; filter(meds,true); });
        filter(meds,meds ? state.completed : state.history);
    }
    // Применяет выбранный фильтр и обновляет подписи пустого состояния и список записей.
    private void filter(boolean meds, boolean past) {
        highlight(text(R.id.allMeds),meds && !state.courses && state.all);
        highlight(text(R.id.first),!past && !(meds && !state.courses && state.all));
        highlight(text(R.id.second),past && !(meds && !state.courses && state.all));
        if (meds) {
            state.completed = past;
            if(state.courses) empty(R.drawable.art_meds,R.string.course_empty,R.string.course_hint);
            else if(state.all) empty(R.drawable.art_meds,R.string.no_drugs,R.string.add_drug_hint);
            else empty(R.drawable.art_meds,past ? R.string.no_done : R.string.no_meds,
                        past ? R.string.done_hint : R.string.meds_hint);
        }
        else {
            state.history = past;
            empty(R.drawable.art_visits,past ? R.string.no_history : R.string.no_visit,
                    past ? R.string.history_hint : R.string.add_visit_hint);
        }
        lists.render(page);
    }
    // Меняет оформление кнопки в зависимости от того, выбран ли соответствующий фильтр.
    private void highlight(TextView button,boolean active) {
        button.setSelected(active);
        button.setBackgroundResource(active ? R.drawable.chip : 0);
        button.setTextColor(active ? Color.WHITE : 0xFFAFBAC8);
    }
    // Настраивает экран параметров: уведомления, данные профиля, статистику и выход из аккаунта.
    private void settings() {
        inflate(R.layout.settings);
        LinearLayout panel=(LinearLayout)text(R.id.stats).getParent();
        lists.button(panel,R.string.channel,false,()->{
            if(android.os.Build.VERSION.SDK_INT>=33 && host.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED
                    && !host.getPreferences(0).getBoolean("asked",false)){
                host.getPreferences(0).edit().putBoolean("asked",true).apply();
                host.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},51);
            } else host.startActivity(new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,host.getPackageName()));
        });
        text(R.id.profile).setText(host.getString(R.string.account,auth.name().isEmpty()?auth.account():auth.name()));
        text(R.id.version).setText(host.getString(R.string.version,BuildConfig.VERSION_NAME));
        text(R.id.profile).setOnClickListener(v -> detail(R.string.profile));
        text(R.id.stats).setOnClickListener(v -> detail(R.string.stats));
        text(R.id.logout).setOnClickListener(v -> new AlertDialog.Builder(host)
                .setTitle(R.string.exit_title).setMessage(R.string.exit_note)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.exit_yes,(dialog, which) -> auth.submit("","","",""))
                .show());
        updateLogout(auth.result.getValue() == null ? 0 : auth.result.getValue());
    }
    // Обновляет элементы профиля или кнопки выхода и показывает сообщение об ошибке авторизации.
    void updateLogout(int error) {
        host.findViewById(R.id.cardProgress).setVisibility(state.records.busy || auth.busy ? View.VISIBLE : View.GONE);
        if (state.tab != Tab.SETTINGS) return;
        if (state.detail == R.string.profile) {
            text(R.id.heading).setText(auth.name().isEmpty()?host.getString(R.string.name_missing):auth.name());
            text(R.id.explanation).setText(host.getString(R.string.profile_login,auth.account()));
            if(error!=0) Toast.makeText(host,error,Toast.LENGTH_LONG).show();
            return;
        }
        if(state.detail!=0) return;
        text(R.id.logout).setEnabled(!auth.busy);
        text(R.id.logout).setText(auth.busy ? R.string.loading : R.string.logout);
        text(R.id.logoutError).setText(error == 0 ? "" : host.getString(error));
    }
    // Открывает подробный экран профиля или статистики и формирует его содержимое.
    private void detail(int title) {
        if (auth.busy) return;
        host.findViewById(R.id.cardProgress).setVisibility(state.records.busy || auth.busy ? View.VISIBLE : View.GONE);
        page.removeAllViews();
        state.detail = title;
        inflate(R.layout.detail);
        text(R.id.detailTitle).setText(title);
        text(R.id.back).setOnClickListener(v -> select(Tab.SETTINGS));
        if (title == R.string.profile) {
            empty(R.drawable.mark,R.string.login,R.string.login);
            updateLogout(0);
            LinearLayout box=(LinearLayout)text(R.id.explanation).getParent();
            lists.button(box,R.string.change_login,false,()->credentials(true));
            lists.button(box,R.string.change_pass,false,()->credentials(false));
            lists.button(box,R.string.rename,true,()-> {
                if(auth.busy) return;
                EditText input=new EditText(host);
                input.setHint(R.string.display_name);
                input.setSingleLine();
                input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
                input.setText(auth.name());
                AlertDialog dialog=new AlertDialog.Builder(host).setTitle(R.string.display_name)
                        .setView(input).setNegativeButton(R.string.cancel,null)
                        .setPositiveButton(R.string.save,null).show();
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                    String name=input.getText().toString().trim();
                    if(name.isEmpty()) {input.setError(host.getString(R.string.name_error)); return;}
                    auth.rename(name);
                    dialog.dismiss();
                });
            });
        }
        else {
            empty(R.drawable.ic_chart,R.string.no_stats,R.string.stats_hint);
            Filters filter=state.report;
            LinearLayout box=(LinearLayout)text(R.id.explanation).getParent();
            lists.button(box,R.string.report_filter,true,()->filter.dialog(lists,RecordsModel.INTAKE,this::display));
            String name=host.getString(R.string.any_drug);
            for(org.json.JSONObject m:state.records.rows(RecordsModel.MED))
                if(m.optString("id").equals(filter.choice)) name=m.optString("name");
            if(filter.active()) lists.label(box,name+" · "+(filter.from==null?"…":filter.from)+" — "+(filter.to==null?"…":filter.to),14,RecordUi.GREY);
            // Подсчитываем посещённые, пропущенные, перенесённые и запланированные визиты.
            int attended=0,absent=0,moved=0,planned=0;
            for(org.json.JSONObject visit:state.records.rows(RecordsModel.VISIT)){
                if(!filter.range(visit))continue;
                switch(visit.optString("status")){
                    case "attended" -> attended++;
                    case "missed" -> absent++;
                    case "moved" -> moved++;
                    default -> planned++;
                }
            }
            if(attended+absent+moved+planned>0) lists.label(box,
                    host.getString(R.string.visit_summary,attended,absent,moved,planned),15,RecordUi.LIGHT);
            // Подсчитываем выполненные и пропущенные приёмы лекарств для расчёта процента выполнения.
            int taken=0,missed=0;
            for(org.json.JSONObject item:state.records.rows(RecordsModel.INTAKE)) {
                if(!filter.range(item)||(!filter.choice.isEmpty()&&!filter.choice.equals(item.optString("medicine"))))continue;
                if(lists.status(item)==R.string.taken) taken++;
                if(lists.status(item)==R.string.missed) missed++;
            }
            if(taken+missed>0) {
                text(R.id.heading).setText(host.getString(R.string.rate,Math.round(100f*taken/(taken+missed))));
                text(R.id.explanation).setText(host.getString(R.string.stat_summary,taken,missed));
            }
        }
    }

    // Создаёт диалог изменения логина или пароля и проверяет введённые данные перед отправкой.
    private void credentials(boolean login) {
        if(auth.busy)return;
        LinearLayout box=new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18),0,dp(18),0);
        EditText current=field(box,R.string.current_pass,true);
        EditText value=field(box,login?R.string.new_login:R.string.new_pass,!login);
        EditText repeat=login?null:field(box,R.string.repeat,true);
        ScrollView scroll=new ScrollView(host);scroll.addView(box);
        AlertDialog d=new AlertDialog.Builder(host).setTitle(login?R.string.change_login:R.string.change_pass)
                .setView(scroll).setMessage(R.string.relogin).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,null).show();
        // Проверяем заполнение полей и корректность новых данных перед изменением учётных данных.
        d.getButton(-1).setOnClickListener(v->{
            String input=value.getText().toString();
            if(current.length()==0){current.setError(host.getString(R.string.required));return;}
            if(login && !input.matches("[a-z]{3,50}")){value.setError(host.getString(R.string.invalid_login));return;}
            if(!login && (input.length()<8||input.length()>50||input.trim().isEmpty())){
                value.setError(host.getString(R.string.invalid_pass));return;
            }
            if(!login && !input.equals(repeat.getText().toString())){repeat.setError(host.getString(R.string.mismatch));return;}
            auth.change(current.getText().toString(),login?input:null,login?null:input);
            d.dismiss();
        });
    }

    // Создаёт поле ввода с заданной подсказкой и, при необходимости, скрытым вводом символов.
    private EditText field(LinearLayout box,int hint,boolean secret) {
        EditText input=new EditText(host);
        input.setSingleLine();input.setHint(hint);
        input.setInputType(secret?129:android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|1);
        box.addView(input);
        return input;
    }
}

