package com.kdt.mcgui;

import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.widget.TextView;
import android.util.Base64;
import android.util.LruCache;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.*;
import java.io.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import space.drexclient.launcher.authenticator.accounts.Account;

public final class AccountBadge {
    private static final ExecutorService worker=Executors.newFixedThreadPool(2);
    private static final LruCache<String,Bitmap> heads=new LruCache<>(64);
    public static void bind(TextView name, Account account){
        String type=account.authType.name();
        String provider="MICROSOFT".equals(type)?"Microsoft":"ELY_BY".equals(type)?"Ely.by":"Local";
        name.setSingleLine(false);name.setMaxLines(2);name.setTextSize(14);
        name.setText(account.launcherName()+"\n"+provider);
        String key=type+"|"+account.username+"|"+account.profileId;
        name.setTag(key);
        Bitmap cached=heads.get(key);
        if(cached!=null){display(name,cached);return;}
        worker.execute(()->{
            try{
                Bitmap face=resolve(type,account.username,account.profileId);
                if(face==null)return;
                heads.put(key,face);
                name.post(()->{if(key.equals(name.getTag()))display(name,face);});
            }catch(Exception ignored){}
        });
    }
    private static void display(TextView label,Bitmap head){
        BitmapDrawable icon=new BitmapDrawable(label.getResources(),head);icon.setFilterBitmap(false);
        int px=Math.round(32*label.getResources().getDisplayMetrics().density);
        icon.setBounds(0,0,px,px);label.setCompoundDrawablesRelative(icon,null,null,null);
    }
    private static byte[] get(String address)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setConnectTimeout(6000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);
        try{if(c.getResponseCode()!=200)return null;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>1048576)return null;out.write(b,0,n);}return out.toByteArray();}
        }finally{c.disconnect();}
    }
    private static JSONObject json(String url)throws Exception{byte[] b=get(url);return b==null?null:new JSONObject(new String(b,"UTF-8"));}
    private static Bitmap resolve(String type,String name,String profile)throws Exception{
        if(name==null||!name.matches("[a-zA-Z0-9_]{1,16}"))return null;
        String url=null;
        if("ELY_BY".equals(type)){
            JSONObject textures=json("https://skinsystem.ely.by/textures/"+name);
            if(textures==null||textures.optJSONObject("SKIN")==null)return null;
            URL skin=new URL(textures.getJSONObject("SKIN").getString("url"));
            String host=skin.getHost(),path=skin.getPath();
            if("ely.by".equalsIgnoreCase(host)&&path.matches("/storage/skins/[0-9a-fA-F]+[.]png"))
                url="https://ely.by"+path;
            else if("textures.minecraft.net".equalsIgnoreCase(host)&&path.matches("/texture/[0-9a-fA-F]+"))
                url="https://textures.minecraft.net"+path;
            else return null;
        }
        else{
            String id=profile==null?"":profile.replace("-","");
            if("LOCAL".equals(type)||!id.matches("[0-9a-fA-F]{32}")){
                JSONObject lookup=json("https://api.mojang.com/users/profiles/minecraft/"+name);
                if(lookup==null)return null;id=lookup.getString("id");
            }
            if(!id.matches("[0-9a-fA-F]{32}"))return null;
            JSONObject data=json("https://sessionserver.mojang.com/session/minecraft/profile/"+id);
            if(data==null)return null;
            JSONArray props=data.getJSONArray("properties");
            for(int i=0;i<props.length();i++){JSONObject p=props.getJSONObject(i);if(!"textures".equals(p.optString("name")))continue;
                JSONObject t=new JSONObject(new String(Base64.decode(p.getString("value"),Base64.DEFAULT),"UTF-8")).getJSONObject("textures");
                if(!t.has("SKIN"))return null;URL u=new URL(t.getJSONObject("SKIN").getString("url"));
                if(!"textures.minecraft.net".equalsIgnoreCase(u.getHost())||!u.getPath().matches("/texture/[0-9a-fA-F]+"))return null;
                url="https://textures.minecraft.net"+u.getPath();break;}
        }
        if(url==null)return null;byte[] bytes=get(url);if(bytes==null)return null;
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        if(o.outWidth<64||o.outWidth>1024||o.outWidth%64!=0||(o.outHeight!=o.outWidth&&o.outHeight*2!=o.outWidth))return null;
        Bitmap skin=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(skin==null)return null;
        int k=o.outWidth/64;Bitmap head=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(head);
        for(int x:new int[]{8,40})canvas.drawBitmap(skin,new Rect(x*k,8*k,(x+8)*k,16*k),new Rect(0,0,32,32),null);
        skin.recycle();return head;
    }
}
