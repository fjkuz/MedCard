package ru.practice.medcard;

import androidx.lifecycle.*;
import java.util.concurrent.*;

/** Общее состояние двух форм и сессии при повороте устройства. */
public final class AuthViewModel extends ViewModel {
    final MutableLiveData<Integer> result = new MutableLiveData<>(0);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AuthRepository repository = new AuthRepository();
    boolean registering, busy;
    String pass = "", confirmation = "";
    String account() { return repository.account; }

    String token() { return repository.token(); }
    void expired() {
        repository.expire();
        result.setValue(R.string.expired);
    }

    String name() { return repository.name==null?"":repository.name; }

    void change(String current,String login,String password) {
        if(busy) return;
        busy=true;
        result.setValue(0);
        worker.execute(()->{
            int message=repository.change(current,login,password);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                busy=false;
                if(message==R.string.expired) expired();
                else result.setValue(message);
            });
        });
    }

    void rename(String value) {
        if(busy) return;
        busy=true;
        result.setValue(0);
        worker.execute(()->{
            int message=repository.rename(value.trim());
            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                busy=false;
                if(message==R.string.expired) expired();
                else result.setValue(message);
            });
        });
    }

    void submit(String login, String password, String repeat,String displayName) {
        if(registering && displayName.trim().isEmpty()) {result.setValue(R.string.name_error); return;}
        if (busy) return;
        if (account() == null) {
            int error = validate(login,password,repeat);
            if (error != 0) { result.setValue(error); return; }
        }
        busy = true;
        result.setValue(0);
        worker.execute(() -> {
            int message = repository.submit(registering,login,password,displayName);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                busy = false;
                if (message == 0) {
                    registering = false;
                    pass = confirmation = "";
                }
                result.setValue(message);
            });
        });
    }

    private int validate(String name, String password, String repeat) {
        if (!name.matches("[a-z]{3,50}")) return R.string.invalid_login;
        if (password.length()<8 || password.length()>50 || password.trim().isEmpty()) return R.string.invalid_pass;
        if (registering && !password.equals(repeat)) return R.string.mismatch;
        return 0;
    }
    @Override protected void onCleared() { worker.shutdownNow(); }
}
