package ru.practice.medcard;

import androidx.lifecycle.ViewModel;
import java.time.LocalDate;

/** Навигация в пределах текущей сессии. */
public final class HomeViewModel extends ViewModel {
    enum Tab {
        JOURNAL(R.string.journal, R.drawable.ic_book),
        MEDS(R.string.meds, R.drawable.ic_pills),
        VISITS(R.string.visits, R.drawable.ic_heart),
        SETTINGS(R.string.settings, R.drawable.ic_gear);

        final int label, icon;
        Tab(int label, int icon) { this.label = label; this.icon = icon; }
    }

    Tab tab = Tab.JOURNAL;
    final RecordsModel records = new RecordsModel();
    final Filters drugs=new Filters(), doctors=new Filters(), report=new Filters();
    int detail;
    boolean courses, early;
    String courseQuery="";
    boolean all = true;
    @Override protected void onCleared() { records.worker.shutdownNow(); }
    LocalDate day = LocalDate.now(RecordsModel.ZONE);
    boolean expanded, completed, history;

    void reset() {
        courses=early=false;courseQuery="";
        records.reset(); drugs.reset(); doctors.reset(); report.reset();
        all = true;
        tab = Tab.JOURNAL;
        detail = 0;
        day = LocalDate.now(RecordsModel.ZONE);
        expanded = completed = history = false;
    }
}
