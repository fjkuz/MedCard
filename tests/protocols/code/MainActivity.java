package ru.practice.medcard;

import android.os.Bundle;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.*;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.activity.OnBackPressedCallback;

/** Переключение между авторизацией и основной навигацией. */
public class MainActivity extends FragmentActivity {
    private AuthViewModel model;
    private HomeController home;
    private final OnBackPressedCallback registrationBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { if (!model.busy) switchMode(); }
    };
    private EditText displayName, login, password, repeat;
    private CheckBox show;
    private Button submit, toggle;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        model = new ViewModelProvider(this).get(AuthViewModel.class);
        getOnBackPressedDispatcher().addCallback(this, registrationBack);
        model.result.observe(this,this::render);
        render(model.result.getValue() == null ? 0 : model.result.getValue());
    }

    @Override protected void onRestart(){
        super.onRestart();
        if(home!=null)home.refreshOnReturn();
    }

    @Override protected void onNewIntent(android.content.Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        if(home!=null) home.openNotification();
    }

    private void bindForm() {
        setContentView(R.layout.main);
        displayName = findViewById(R.id.displayName);
        login = findViewById(R.id.login);
        login.setImeHintLocales(new android.os.LocaleList(java.util.Locale.ENGLISH));
        login.setFilters(new android.text.InputFilter[] {
            (source,start,end,dest,from,to) -> {
                if (source.subSequence(start,end).toString().matches("[a-z]*")) return null;
                login.post(() -> login.setError(getString(R.string.invalid_login)));
                return dest.subSequence(from,to);
            },
            new android.text.InputFilter.LengthFilter(50)
        });
        password = findViewById(R.id.password);
        repeat = findViewById(R.id.repeat);
        show = findViewById(R.id.show);
        submit = findViewById(R.id.submit);
        toggle = findViewById(R.id.toggle);
        password.setText(model.pass);
        repeat.setText(model.confirmation);
        show.setOnCheckedChangeListener((v, checked) -> {
            for (EditText field : new EditText[]{password,repeat}) {
                field.setTransformationMethod(checked ? null : PasswordTransformationMethod.getInstance());
                field.setSelection(field.length());
            }
        });
        toggle.setOnClickListener(v -> switchMode());
        submit.setOnClickListener(v -> model.submit(login.getText().toString(),
                password.getText().toString(),repeat.getText().toString(),displayName.getText().toString()));
    }

    private void switchMode() {
        model.registering = !model.registering;
        clearSecrets();
        model.result.setValue(0);
    }

    private void clearSecrets() {
        show.setChecked(false);
        password.setText("");
        repeat.setText("");
        model.pass = model.confirmation = "";
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if (home == null) {
            model.pass = password.getText().toString();
            model.confirmation = repeat.getText().toString();
        }
        super.onSaveInstanceState(out);
    }


    private void render(int error) {
        registrationBack.setEnabled(model.account() == null && model.registering);
        if (model.account() != null) {
            if (home == null) {
                if (login != null) {
                    clearSecrets();
                    login.setText("");
                    getSystemService(android.view.inputmethod.InputMethodManager.class)
                            .hideSoftInputFromWindow(login.getWindowToken(),0);
                }
                home = new HomeController(this,new ViewModelProvider(this).get(HomeViewModel.class),model);
            }
            home.updateLogout(error);
            return;
        }
        if (home != null) {
            home.close();
            home = null;
            login = null;
        }
        if (login == null) bindForm();
        boolean reg = model.registering;
        for (View v : new View[]{displayName,login,password,repeat,show,submit,toggle}) v.setEnabled(!model.busy);
        displayName.setVisibility(reg ? View.VISIBLE : View.GONE);
        repeat.setVisibility(reg ? View.VISIBLE : View.GONE);
        toggle.setText(reg ? R.string.existing : R.string.create);
        ((TextView)findViewById(R.id.title)).setText(reg ? R.string.register : R.string.welcome);
        ((TextView)findViewById(R.id.subtitle)).setText(reg ? R.string.register_hint : R.string.login_hint);
        findViewById(R.id.authProgress).setVisibility(model.busy ? View.VISIBLE : View.GONE);
        submit.setText(model.busy ? R.string.loading : reg ? R.string.create : R.string.submit);
        TextView message = findViewById(R.id.error);
        message.setVisibility(error == 0 ? View.GONE : View.VISIBLE);
        if (error != 0) message.setText(error);
    }
}
