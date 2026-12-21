package ru.practice.medcard;

import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static android.view.ViewGroup.LayoutParams.*;

/** Календарь журнала с выбором даты в пределах недели или месяца. */
final class JournalCalendar {
    private static final Locale RU = Locale.forLanguageTag("ru");
    private final View page;
    private final HomeViewModel state;
    private final LinearLayout calendar;
    private final Runnable changed;
    private final int height;

    JournalCalendar(View page, HomeViewModel state, Runnable changed) {
        this.page = page;
        this.state = state;
        this.changed = changed;
        calendar = page.findViewById(R.id.calendar);
        height = Math.round(page.getResources().getDisplayMetrics().density * 48);
        page.findViewById(R.id.previous).setOnClickListener(v -> move(-1));
        page.findViewById(R.id.next).setOnClickListener(v -> move(1));
        page.findViewById(R.id.month).setOnClickListener(v -> {
            state.expanded = !state.expanded;
            render();
        });
        render();
    }

    private void move(int step) {
        state.day = state.expanded ? state.day.plusMonths(step) : state.day.plusWeeks(step);
        render();
    }

    private void select(LocalDate date) {
        state.day = date;
        state.expanded = false;
        render();
    }

    private String dateLabel(LocalDate date, String pattern) {
        String s = date.format(DateTimeFormatter.ofPattern(pattern,RU));
        return s.substring(0,1).toUpperCase(RU) + s.substring(1);
    }

    private void render() {
        TextView month = page.findViewById(R.id.month);
        boolean expanded = state.expanded;
        month.setText(dateLabel(state.day,"LLLL yyyy"));
        month.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,
                expanded ? R.drawable.ic_up : R.drawable.ic_down,0);
        month.setContentDescription(month.getText() + ". " + page.getResources().getString(
                expanded ? R.string.collapse : R.string.expand));
        describe(R.id.previous,expanded ? R.string.previous_month : R.string.previous_period);
        describe(R.id.next,expanded ? R.string.next_month : R.string.next_period);
        TextView title = page.findViewById(R.id.dayTitle);
        title.setText(dateLabel(state.day,"EEEE, d MMMM"));
        calendar.removeAllViews();
        LocalDate anchor = expanded ? state.day.withDayOfMonth(1) : state.day;
        int offset = anchor.getDayOfWeek().getValue()-1;
        LocalDate monday = anchor.minusDays(offset);
        LinearLayout names = row();
        for (int i=0;i<7;i++) {
            TextView label = cell(names,height*2/3);
            label.setText(dateLabel(monday.plusDays(i),"EE"));
            label.setTextColor(0xFFA8B1C0);
            label.setTextSize(13);
        }
        int weeks = expanded ? (offset + anchor.lengthOfMonth() + 6)/7 : 1;
        for (int week=0;week<weeks;week++) week(row(),monday.plusWeeks(week));
        changed.run();
    }

    private void describe(int id, int label) {
        page.findViewById(id).setContentDescription(page.getResources().getString(label));
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(page.getContext());
        calendar.addView(row,MATCH_PARENT,WRAP_CONTENT);
        return row;
    }

    private TextView cell(LinearLayout row, int size) {
        TextView label = new TextView(page.getContext());
        label.setGravity(Gravity.CENTER);
        row.addView(label,new LinearLayout.LayoutParams(0,size,1));
        return label;
    }

    private void week(LinearLayout row, LocalDate first) {
        for (int i=0;i<7;i++) {
            LocalDate day = first.plusDays(i);
            boolean selected = day.equals(state.day);
            boolean outside = state.expanded && day.getMonth()!=state.day.getMonth();
            FrameLayout box = new FrameLayout(page.getContext());
            row.addView(box,new LinearLayout.LayoutParams(0,height,1));
            TextView number = new TextView(page.getContext());
            int size = height*5/6;
            box.addView(number,new FrameLayout.LayoutParams(size,size,Gravity.CENTER));
            number.setGravity(Gravity.CENTER);
            number.setText(String.valueOf(day.getDayOfMonth()));
            number.setTextSize(16);
            number.setTypeface(Typeface.DEFAULT_BOLD);
            number.setTextColor(selected ? 0xFF11392F : outside ? 0xFF929AAB : 0xFFE5EAF2);
            number.setBackgroundResource(selected ? R.drawable.picked :
                    day.equals(LocalDate.now(RecordsModel.ZONE)) ? R.drawable.today : outside ? 0 : R.drawable.orb);
            box.setFocusable(true);
            box.setSelected(selected);
            box.setContentDescription(dateLabel(day,"EEEE, d MMMM yyyy"));
            box.setOnClickListener(v -> select(day));
        }
    }
}


