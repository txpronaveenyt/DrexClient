package space.drexclient.launcher.utils.jre;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.util.List;
import java.util.zip.*;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.fragments.LocalCosmetics;

public final class WardrobeBootstrap {
    public static void attach(Context context, Instance instance,List<String> args) {
        String v=instance.versionId;
        if(!LocalCosmetics.supported(v))return;
        String asset=v.endsWith("-1.21.11")?"drex-cosmetics-modern.jar":"drex-cosmetics-0.2.0.jar";
        try{
            File[] mods=new File(instance.getGameDirectory(),"mods").listFiles((f,n)->n.endsWith(".jar")||n.endsWith(".jar.disabled"));
            File installed=null;
            if(mods!=null)for(File candidate:mods){
                if(!isCompanion(candidate))continue;
                if(candidate.getName().endsWith(".disabled") || installed!=null)return;
                installed=candidate;
            }
            if(installed!=null){
                if(isBundledLegacy(installed))copyAsset(context,asset,installed);
                return;
            }
            File file=new File(context.getCacheDir(),asset);
            copyAsset(context,asset,file);
            args.add("-Dfabric.addMods="+file.getAbsolutePath());
        }catch(IOException failure){android.util.Log.w("DrexClient","Wardrobe companion unavailable",failure);}
    }

    private static void copyAsset(Context context,String asset,File file)throws IOException{
            AtomicFile output=new AtomicFile(file);
            try(InputStream input=context.getAssets().open("drex/"+asset)){
                FileOutputStream out=output.startWrite();
                try{byte[] block=new byte[8192];int n;while((n=input.read(block))!=-1)out.write(block,0,n);output.finishWrite(out);}
                catch(IOException e){output.failWrite(out);throw e;}
            }
    }

    private static boolean isCompanion(File file){
        try(ZipFile zip=new ZipFile(file)){
            ZipEntry meta=zip.getEntry("fabric.mod.json");
            if(meta==null||meta.getSize()<=0||meta.getSize()>65536)return false;
            byte[] raw=new byte[(int)meta.getSize()];
            try(DataInputStream in=new DataInputStream(zip.getInputStream(meta))){in.readFully(raw);}
            return "drex_cosmetics".equals(new JSONObject(new String(raw,"UTF-8")).optString("id"));
        }catch(Exception ignored){return false;}
    }

    // Only replace exact companion binaries shipped with an earlier launcher release.
    private static boolean isBundledLegacy(File file)throws IOException{
        java.security.MessageDigest digest;
        try{digest=java.security.MessageDigest.getInstance("SHA-256");}
        catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
        try(InputStream input=new FileInputStream(file)){
            byte[] buffer=new byte[8192];int count;
            while((count=input.read(buffer))!=-1)digest.update(buffer,0,count);
        }
        StringBuilder hex=new StringBuilder();
        for(byte value:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",value&255));
        switch(hex.toString()){
            case "6b9c5cab2a38fd65f5038aafb9750e981ea6cf6167feb6ca438db932fe53aece":
            case "1a1db1a5e93d4b2957da3cbc73c67b44307fa90e5fef130ee0f90ae8ffe57c58":
            case "bb87588edbc01479fe443bb229163638a50b45fd1322831a1b9831a5bbe49459":
            case "17a902ced412e0bcb662c337673d11f75b3cacf86810ead620b0cba1e591c3a2":
            case "25be4c3c72ba89acf69db803fab393e4712ed177b28e8e053e34eaf559af3d3f":
            case "3ef2c0635a3947cd13c1b9ea8b4918da28a6e47206ddac598161f3567cadb346":
            case "41b7c7d8e6fd13991c87b54151da76d4192ed8bc1bf4c4f9a473727fcd6032e1":
            case "4cc435299e99a6d6ac8370802f66b790a7cf198d5c1b8163ae71f818d7d3aa38":
            case "5d962b47067e825be387fbd2069c0d2f38fa5ab2a786850964cdf5cb42a957cf":
            case "82d2d816a925af0ce7098c13ea3fe5467047bd2aed36ae65c5556c9d85f9fffc":
            case "89163ecd4cdae0942fcaa0a9dc2a5b193122fde8cc6393f904e3603dc2263d0d":
            case "8d57ebdccc21e40e2ebb88e5a218e76321cec0ec4081448d379f07ddfe8c1c8f":
            case "9ffcb0c82c8ccfaf639b46e8a88d3114f74786dba07b21518d544cc3d97602d3":
            case "ac50189d783408f6169ae037b431dcdd3301f41b4d88dec461eb5f4fc85b4e30":
            case "c389159c06ab795cdc2f53e9ba98448d2737ae6b2407d7925709c9ae50816a89":
            case "c55394acf31a599a68024d6e7859659e152d542a757ee84619c840f51287a942":
            case "cc1f91bfa9c97e079a7f219d4a9c2afbfb0aadf40903858b6c1ce8aad0349180":
            case "fb2d345e07b6bc043d382c5cd2cf93ba8e29f554d8f6967f620411ec6bbba5f2":
            case "fb903cd623ab74a993ebb7933a42eb9eeceb2e4e00cc269b1c439c87af46c7c2":
            case "fe5e5c76a93415e7138ffed36435eda197759dcffab8361183bbcafc75f5831f":
            case "17dc331e5b19bdda442c570db92b6f506e6089d48b41a3918125a9faa81c8dbd":
            case "1accc99eaff637c3a056208189d1349ba6c0c0a4ec43908bb307b43bcf2292b9":
            case "744f2d430fe03ed400257820bc2249e350197ddd4392155d9943d37f3ecf0103":
            case "815e83a137b6954c4ae604ed8e7686a13ebeaa04b278c380433f394f781e6ab0":
                return true;
            default:return false;
        }
    }
}
