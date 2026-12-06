package space.drexclient.launcher.authenticator.impl;
import java.io.*;
import java.net.URLEncoder;
final class ElyGrant{
    static String form(boolean refresh,String code)throws IOException{
        String start="client_id="+URLEncoder.encode(space.drexclient.launcher.BuildConfig.DREX_ELY_CLIENT_ID,"UTF-8");
        if(refresh)return start+"&grant_type=refresh_token&refresh_token="+URLEncoder.encode(code,"UTF-8");
        int split=code.indexOf(':');
        if(split<43||split==code.length()-1)throw new IOException("Please restart Ely.by sign-in");
        return start+"&grant_type=authorization_code&code_verifier="+URLEncoder.encode(code.substring(0,split),"UTF-8")+"&code="+URLEncoder.encode(code.substring(split+1),"UTF-8")+"&redirect_uri="+URLEncoder.encode("http://127.0.0.1:43210/callback","UTF-8");
    }
}
