package ru.practice.medcard;
import org.json.JSONObject;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
//Сетевой доступ к аккаунту. Токен живёт только в памяти процесса
final class AuthRepository {
    private String token;
    String account, name;
    String token() { return token; }
    void expire() { account = null; name = null; token = null; }

    static int networkError(Exception error){
        if(error instanceof UnknownHostException)return R.string.dns_error;
        if(error instanceof SocketTimeoutException)return R.string.timeout_error;
        if(error instanceof javax.net.ssl.SSLException)return R.string.tls_error;
        return R.string.offline;
    }
    int submit(boolean registration, String login, String password, String displayName) {
        try {
            if (account != null) {
                int status = request("/auth/logout", null);
                if (status == 204 || status == 401) {
                    token = null;
                    account = null;
                    return 0;
                }
                return R.string.offline;
            }
            JSONObject form = new JSONObject().put("login", login).put("password", password);
            if (registration) form.put("name",displayName.trim());
            int status = request(registration ? "/auth/register" : "/auth/login", form);
            if (status == 409) return R.string.duplicate;
            if (status == 401) return R.string.wrong;
            if (status == 400) return R.string.bad_input;
            return account != null ? 0 : R.string.offline;
        }
        catch (Exception ex) {
            return networkError(ex);
        }
    }
    int change(String current,String login,String password) {
        try {
            int code=request("/me/credentials",new JSONObject().put("current",current)
                .put("login",login).put("password",password));
            if(code==204){expire();return R.string.changed_signin;}
            if(code==401) return R.string.expired;
            if(code==403) return R.string.wrong_current;
            if(code==409) return R.string.duplicate;
            return code==400?R.string.bad_input:R.string.offline;
        } catch(Exception ex){return networkError(ex);}
    }

    int rename(String value) {
        try {
            int code=request("/me/name",new JSONObject().put("name",value));
            if(code==401) return R.string.expired;
            if(code==400) return R.string.name_error;
            if(code!=200) return R.string.offline;
            name=value;
            return 0;
        } catch(Exception error) { return networkError(error); }
    }

    private int request(String route, JSONObject form) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(BuildConfig.API + route).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(BuildConfig.API.startsWith("https://") ? 120000 : 10000);
            conn.setRequestMethod("POST");
            if (token!=null) conn.setRequestProperty("Authorization", "Bearer " + token);
            if (form!=null) {
                conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
                conn.setDoOutput(true);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(form.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = conn.getResponseCode();
            if (route.startsWith("/auth/") && form != null && (status == 200 || status == 201)) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    JSONObject session = new JSONObject(reader.readLine());
                    token = session.getString("token");
                    name = session.getJSONObject("account").optString("name","");
                    if(session.getJSONObject("account").isNull("name")) name="";
                    account = session.getJSONObject("account").getString("login");
                }
            }
            return status;
        }
        finally {
            conn.disconnect();
        }
    }
}
