package ru.practice.medcard;

import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.json.JSONObject;
import static android.view.ViewGroup.LayoutParams.*;
import static ru.practice.medcard.RecordsModel.*;

/** Общие элементы списков, карточек и форм. */
class RecordUi {
    final MainActivity host;
    final HomeViewModel state;
    final RecordsModel model;
    final AuthViewModel auth;
    final Runnable display;
    static final int LIGHT=0xFFF0F3FA, GREY=0xFFB2BAC9, ORANGE=0xFFED3551, GREEN=0xFF33B9BB;
    static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("d MMMM yyyy",Locale.forLanguageTag("ru"));
    static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");

    RecordUi(MainActivity host,HomeViewModel state,AuthViewModel auth,Runnable display) {
        this.host=host;
        this.state=state;
        this.auth=auth;
        this.display=display;
        model=state.records;
    }

    int dp(int size) { return Math.round(size*host.getResources().getDisplayMetrics().density); }
    String str(int label,Object... args) { return host.getString(label,args); }

    LinearLayout group(LinearLayout parent,int bg,boolean vertical) {
        LinearLayout box=new LinearLayout(host);
        box.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackgroundResource(bg);
        int p=bg==0 ? 0 : dp(16);
        box.setPadding(p,p,p,p);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
        lp.topMargin=dp(10);
        parent.addView(box,lp);
        return box;
    }

    TextView label(LinearLayout parent,String value,int size,int color) {
        TextView t=new TextView(host);
        t.setText(value);
        if ((parent.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK)==Gravity.CENTER_HORIZONTAL) t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setTextSize(size);
        t.setTextColor(color);
        if(size>=17) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0,dp(3),0,dp(3));
        parent.addView(t);
        return t;
    }

    // Подсказка остаётся под полем до следующего изменения значения.
    void showFieldError(EditText field,int message) {
        LinearLayout parent=(LinearLayout)field.getParent();
        TextView hint=parent.findViewWithTag(field);
        if(hint==null){
            hint=new TextView(host);
            hint.setTag(field);
            hint.setTextColor(0xFFFF8296);
            hint.setTextSize(14);
            hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            parent.addView(hint,parent.indexOfChild(field)+1);
            TextView target=hint;
            field.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(android.text.Editable value){
                    target.setVisibility(View.GONE);
                    field.setBackgroundResource(R.drawable.field);
                }
            });
        }
        hint.setText(message);
        hint.setVisibility(View.VISIBLE);
        field.setBackgroundResource(R.drawable.invalid_field);
        field.requestFocus();
    }

    TextView button(LinearLayout parent,int title,boolean primary,Runnable click) {
        TextView b=label(parent,str(title),16,primary?0xFF0C3329:LIGHT);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundResource(primary?R.drawable.primary:R.drawable.field);
        b.setMinimumHeight(dp(52));
        b.setFocusable(true);
        b.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
        lp.topMargin=dp(14);
        b.setLayoutParams(lp);
        return b;
    }

    String value(JSONObject obj,String key) { return obj.isNull(key)?"":obj.optString(key); }
    String dose(JSONObject item) {
        String amount=new java.math.BigDecimal(value(item,"dose")).stripTrailingZeros().toPlainString();
        return str(R.string.planned_dose,amount.replace('.',','),value(item,"unit"));
    }
    String moment(LocalDateTime at) { return str(R.string.time_label,DATE.format(at),str(R.string.time_zone,CLOCK.format(at))); }

    int status(JSONObject row) {
        if(row.has("medicine") && row.optString("status").equals("planned")
                && !when(row).plusMinutes(15).isAfter(LocalDateTime.now(ZONE))) return R.string.missed;
        return switch(row.optString("status")) {
            case "taken" -> R.string.taken;
            case "attended" -> R.string.attended;
            case "missed" -> R.string.missed;
            case "moved" -> R.string.moved;
            default -> R.string.planned;
        };
    }

    java.util.List<JSONObject> unreviewed(){
        java.util.List<JSONObject> pending=model.rows(INTAKE);
        pending.removeIf(row->!row.has("reviewed") || row.optBoolean("reviewed") || status(row)!=R.string.missed);
        java.util.Collections.reverse(pending);
        return pending;
    }

    void open(String kind, JSONObject item) {
        if (!model.kind.isEmpty() && model.id!=0) {
            if (model.parentKind.equals(kind) && model.parentId==item.optLong("id")) model.popPage();
            else model.pushPage();
        } else model.clearPage();
        model.kind=kind;
        model.id=item.optLong("id");
        display.run();
    }

    void row(LinearLayout parent,String kind,JSONObject item,boolean journal) {
        boolean med=MED.equals(kind), visit=VISIT.equals(kind);
        LinearLayout line=group(parent,R.drawable.field,false);
        ImageView icon=new ImageView(host);
        icon.setImageResource(visit?R.drawable.art_visits:R.drawable.art_meds);
        line.addView(icon,dp(46),dp(44));
        LinearLayout body=new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12),0,dp(6),0);
        line.addView(body,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        if(!med) label(body,journal?CLOCK.format(when(item)):moment(when(item)),14,ORANGE);
        label(body,value(item,visit?"specialist":"name"),17,LIGHT);
        if(med) label(body,value(item,"type"),14,GREY);
        else {
            String what=visit?str(R.string.appointment):dose(item);
            label(body,visit && status(item)==R.string.attended?str(R.string.attended):str(R.string.time_label,what,str(status(item))),14,
                    status(item)==R.string.planned?GREY:status(item)==R.string.missed?ORANGE:GREEN);
        }
        ImageView arrow=new ImageView(host);
        arrow.setImageResource(R.drawable.ic_next);
        line.addView(arrow,dp(18),dp(20));
        line.setFocusable(true);
        line.setOnClickListener(v -> open(kind,item));
    }
}
