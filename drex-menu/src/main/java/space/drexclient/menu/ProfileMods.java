package space.drexclient.menu;

import java.io.*;
import java.lang.reflect.Method;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.jar.*;
import java.util.stream.Stream;

/** Edits only the active Fabric profile. Mutations are serialized by the menu worker. */
final class ProfileMods {
    volatile String progress="";
    final Path folder;
    final String version;
    private final Object gson;
    private final Method parse;
    private static final String API="https://api.modrinth.com/v2/";
    ProfileMods(File game,String version,ClassLoader loader)throws Exception{
        this.version=version; folder=new File(game,"mods").toPath().toAbsolutePath().normalize();
        Files.createDirectories(folder);
        Class<?> json=Class.forName("com.google.gson.Gson",true,loader);
        gson=json.getConstructor().newInstance();parse=json.getMethod("fromJson",String.class,Class.class);
    }
    static final class Mod {
        final long modified; int[] logo; final Path path;final String id,title,version;final boolean enabled;
        Mod(Path path,String id,String title,String version){modified=path.toFile().lastModified();this.path=path;this.id=id;this.title=title;this.version=version;enabled=path.toString().endsWith(".jar");}
    }
    static final class Result {
        final String project,title,icon,description; volatile int[] logo;
        Result(String p,String t,String i,String d){project=p;title=t;icon=i;description=d;}
    }
    Object json(String value)throws Exception{return parse.invoke(gson,value,Object.class);}
    static Map map(Object obj)throws IOException{
        if(!(obj instanceof Map))throw new IOException("Invalid project metadata");return (Map)obj;
    }
    static List list(Object obj)throws IOException{
        if(!(obj instanceof List))throw new IOException("Invalid version list");return (List)obj;
    }
    static String str(Map m,String key)throws IOException{
        Object s=m.get(key);if(!(s instanceof String))throw new IOException("Missing "+key);return (String)s;
    }
    static String enc(String s)throws IOException{return URLEncoder.encode(s,"UTF-8");}
    static String text(InputStream in,int max)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();copy(in,out,max);return out.toString("UTF-8");
    }
    static void copy(InputStream in,OutputStream out,long max)throws IOException{
        byte[] b=new byte[32768];long total=0;int n;
        while((n=in.read(b))!=-1){if((total+=n)>max)throw new IOException("File exceeds size limit");out.write(b,0,n);}
    }
    static String hash(Path file)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-512");byte[] buf=new byte[65536];
        try(InputStream in=Files.newInputStream(file)){int n;while((n=in.read(buf))!=-1)digest.update(buf,0,n);}
        StringBuilder s=new StringBuilder();for(byte v:digest.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();
    }
    static HttpURLConnection connect(String url)throws IOException{
        URL u=new URL(url);
        if(!"https".equals(u.getProtocol())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)||!("api.modrinth.com".equals(u.getHost())||"cdn.modrinth.com".equals(u.getHost())||"cdn-raw.modrinth.com".equals(u.getHost())))
            throw new IOException("Unexpected download host");
        HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000);c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent","DrexDevelopment/DrexClient-1.24 (DrexClient.fun)");return c;
    }
    private static HttpURLConnection get(String url)throws IOException{
        for(int hop=0;hop<5;hop++){
            HttpURLConnection c=connect(url);
            int status;
            try{status=c.getResponseCode();}catch(IOException ex){c.disconnect();throw ex;}
            if(status!=301&&status!=302&&status!=303&&status!=307&&status!=308)return c;
            String location=c.getHeaderField("Location");c.disconnect();
            if(location==null)throw new IOException("Download redirect missing destination");
            url=new URL(new URL(url),location).toExternalForm();
        }
        throw new IOException("Too many download redirects");
    }
    private Object api(String path)throws Exception{
        HttpURLConnection c=get(API+path);
        try{int status=c.getResponseCode();if(status==404)return null;
            if(status!=200)throw new IOException("Modrinth HTTP "+status);
            try(InputStream in=c.getInputStream()){return json(text(in,8<<20));}
        }finally{c.disconnect();}
    }
    List<Result> search(String query)throws Exception{return search(query,"mod");}
    List<Result> search(String query,String kind)throws Exception{
        String facets="[[\"project_type:mod\"],[\"categories:fabric\"],[\"versions:"+version+"\"],[\"client_side:required\",\"client_side:optional\"]]";
        if(!kind.equals("mod"))facets="[[\"project_type:"+kind+"\"],[\"versions:"+version+"\"]]";
        List<Result> found=new ArrayList<>();
        for(Object o:list(map(api("search?limit=30&query="+enc(query)+"&facets="+enc(facets))).get("hits"))){
            Map hit=map(o);found.add(new Result(str(hit,"project_id"),str(hit,"title"),Objects.toString(hit.get("icon_url"),""),Objects.toString(hit.get("description"),"")));
        }if(query.trim().isEmpty())Collections.shuffle(found);return found;
    }
    String installPack(Result result,String kind)throws Exception{
        if(!kind.equals("shader")&&!kind.equals("resourcepack"))throw new IOException("Unknown pack type");
        Map project=map(api("project/"+enc(result.project)));
        if(!kind.equals(str(project,"project_type")))throw new IOException("Project type changed");
        List versions=list(api("project/"+enc(result.project)+"/version?game_versions="+enc("[\""+version+"\"]")));
        if(versions.isEmpty())throw new IOException("No compatible release");
        Map release=map(versions.get(0)), chosen=null;
        for(Object item:list(release.get("files"))){
            Map f=map(item);
            if(str(f,"filename").endsWith(".zip")&&(chosen==null||Boolean.TRUE.equals(f.get("primary"))))chosen=f;
        }
        if(chosen==null)throw new IOException("No ZIP in release");
        String name=str(chosen,"filename");
        if(!name.matches("[a-zA-Z0-9_ ()+.\\-]{1,175}\\.zip"))throw new IOException("Invalid pack filename");
        Path dir=folder.resolveSibling(kind.equals("shader")?"shaderpacks":"resourcepacks");Files.createDirectories(dir);
        Path dest=dir.resolve(name);String digest=str(map(chosen.get("hashes")),"sha512");
        if(Files.exists(dest)){if(hash(dest).equalsIgnoreCase(digest))return "Already installed";throw new IOException("A different file has this name");}
        Path tmp=Files.createTempFile(dir,".drex-",".part");
        try{
            progress="Downloading "+name;
            HttpURLConnection c=get(str(chosen,"url"));
            try{if(c.getResponseCode()!=200)throw new IOException("Download HTTP "+c.getResponseCode());
                try(InputStream in=c.getInputStream();OutputStream out=Files.newOutputStream(tmp)){copy(in,out,256L<<20);}
            }finally{c.disconnect();}
            if(!hash(tmp).equalsIgnoreCase(digest))throw new IOException("Checksum mismatch");
            try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(tmp.toFile())){
                if(kind.equals("resourcepack")&&zip.getEntry("pack.mcmeta")==null)throw new IOException("Missing pack.mcmeta");
            }
            Files.move(tmp,dest);
            return kind.equals("shader")?"Installed · select in shader settings":"Installed · select in Resource Packs";
        }finally{Files.deleteIfExists(tmp);}
    }
    static int[] logo(InputStream stream)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();copy(stream,bytes,2<<20);
        try(javax.imageio.stream.ImageInputStream in=new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(bytes.toByteArray()))){
            Iterator<javax.imageio.ImageReader> readers=javax.imageio.ImageIO.getImageReaders(in);
            if(!readers.hasNext())return null;
            javax.imageio.ImageReader reader=readers.next();
            try{reader.setInput(in);int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<1||h<1||w>2048||h>2048)return null;
                javax.imageio.ImageReadParam param=reader.getDefaultReadParam();int step=Math.max(1,Math.min(w,h)/32);
                param.setSourceSubsampling(step,step,0,0);
                java.awt.image.BufferedImage image=reader.read(0,param);int[] pixels=new int[1024];
                for(int y=0;y<32;y++)for(int x=0;x<32;x++)pixels[32*y+x]=image.getRGB(x*image.getWidth()/32,y*image.getHeight()/32);
                return pixels;
            }finally{reader.dispose();}
        }
    }
    void fetchIcon(Result r){
        if(r.icon.isEmpty())return;
        try{HttpURLConnection c=connect(r.icon);
            try(InputStream in=c.getInputStream()){r.logo=logo(in);}finally{c.disconnect();}
        }catch(Exception ignored){}
    }
    Map bulk(String endpoint,String body)throws Exception{
        HttpURLConnection c=connect(API+endpoint);
        try{c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            try(OutputStream out=c.getOutputStream()){out.write(body.getBytes(StandardCharsets.UTF_8));}
            try(InputStream in=c.getInputStream()){return map(json(text(in,16<<20)));}
        }finally{c.disconnect();}
    }
    void catalog(List<Mod> mods,Map<String,String> projects,Set<String> updates)throws Exception{
        if(mods.isEmpty())return;
        Map<String,Mod> hashes=new HashMap<>();
        for(Mod m:mods)hashes.put(hash(m.path),m);
        String body="{\"algorithm\":\"sha512\",\"hashes\":[\""+String.join("\",\"",hashes.keySet())+"\"]";
        Map known=bulk("version_files",body+"}");
        Map next=bulk("version_files/update",body+",\"loaders\":[\"fabric\"],\"game_versions\":[\""+version+"\"]}");
        for(String h:hashes.keySet()){
            if(!(known.get(h) instanceof Map))continue;
            Map old=map(known.get(h));String id=hashes.get(h).id;projects.put(str(old,"project_id"),id);
            if(next.get(h) instanceof Map){Map v=map(next.get(h));
                if(!str(old,"id").equals(str(v,"id"))&&str(v,"date_published").compareTo(str(old,"date_published"))>0)updates.add(id);}
        }
    }
    Mod inspect(Path path)throws Exception{
        try(JarFile j=new JarFile(path.toFile())){
            JarEntry e=j.getJarEntry("fabric.mod.json");if(e==null)return null;
            try(InputStream in=j.getInputStream(e)){Map info=map(json(text(in,2<<20)));String id=str(info,"id");
                Mod m=new Mod(path,id,info.get("name") instanceof String?(String)info.get("name"):id,str(info,"version"));
                Object icon=info.get("icon");
                if(icon instanceof Map){Map sizes=(Map)icon;int best=Integer.MAX_VALUE;Object choice=null;
                    for(Object key:sizes.keySet())try{int d=Math.abs(Integer.parseInt(key.toString())-64);if(d<best){choice=sizes.get(key);best=d;}}catch(NumberFormatException ignored){}
                    icon=choice;}
                if(icon instanceof String){JarEntry entry=j.getJarEntry((String)icon);
                    if(entry!=null && entry.getSize()<=2097152)try(InputStream image=j.getInputStream(entry)){m.logo=logo(image);}catch(Exception | LinkageError ignored){}}
                return m;}
        }
    }
    List<Mod> installed()throws Exception{
        List<Mod> mods=new ArrayList<>();
        try(DirectoryStream<Path> children=Files.newDirectoryStream(folder)){
            for(Path p:children){
                String n=p.getFileName().toString();
                if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||!(n.endsWith(".jar")||n.endsWith(".jar.disabled")))continue;
                try{Mod m=inspect(p);if(m!=null)mods.add(m);}catch(java.util.zip.ZipException invalid){System.err.println("Skipping invalid JAR: "+n);}
            }
        }
        mods.sort(Comparator.comparing(m->m.title,String.CASE_INSENSITIVE_ORDER));return mods;
    }
    private Path stagedDir()throws IOException{return Files.createTempDirectory(folder,".drex-stage-");}
    static void clean(Path dir)throws IOException{
        try(DirectoryStream<Path> items=Files.newDirectoryStream(dir)){for(Path p:items)Files.delete(p);}
        Files.delete(dir);
    }
    // Originals stay in the profile until every download is verified. A failed move rolls back the batch.
    static void commit(LinkedHashMap<Path,Path> moves)throws IOException{
        List<Map.Entry<Path,Path>> done=new ArrayList<>();
        try{for(Map.Entry<Path,Path> m:moves.entrySet()){
            if(Files.exists(m.getValue(),LinkOption.NOFOLLOW_LINKS))throw new IOException("File already exists: "+m.getValue().getFileName());
            Files.move(m.getKey(),m.getValue());done.add(m);
        }}catch(IOException failure){
            Collections.reverse(done);for(Map.Entry<Path,Path> m:done){
                try{Files.move(m.getValue(),m.getKey());}catch(IOException restore){failure.addSuppressed(restore);}
            }throw failure;
        }
    }
    int toggle(List<Mod> mods,boolean enable)throws IOException{
        LinkedHashMap<Path,Path> moves=new LinkedHashMap<>();
        for(Mod m:mods)if(m.enabled!=enable){
            String n=m.path.getFileName().toString();
            moves.put(m.path,m.path.resolveSibling(enable?n.substring(0,n.length()-9):n+".disabled"));
        }
        commit(moves);return moves.size();
    }
    void remove(Mod m)throws IOException{
        Path trash=folder.resolve(".drex-removed");Files.createDirectories(trash);
        Files.move(m.path,trash.resolve(UUID.randomUUID()+"-"+m.path.getFileName()+".removed"));
    }
    Map latest(String id)throws Exception{
        Object data=api("project/"+enc(id)+"/version?loaders="+enc("[\"fabric\"]")+"&game_versions="+enc("[\""+version+"\"]"));
        if(data!=null && !list(data).isEmpty())return map(list(data).get(0));
        throw new IOException("No compatible Fabric version for "+version);
    }
    private class Batch {
        final Path dir;
        final Map<String,List<Mod>> local=new HashMap<>();
        final Set<String> visiting=new HashSet<>();
        final Map<String,Path> staged=new HashMap<>();
        final Set<String> active=new HashSet<>();
        final Map<String,String> requiredVersions=new HashMap<>();
        final LinkedHashMap<Path,Path> moves=new LinkedHashMap<>();
        int count;
        Batch(Path d)throws Exception{
            dir=d;
            for(Mod m:installed())local.computeIfAbsent(m.id,key->new ArrayList<>()).add(m);
        }
        private Mod existing(String id,String digest)throws Exception{
            List<Mod> copies=local.get(id);
            if(copies==null)return null;
            if(copies.size()==1)return copies.get(0);
            // Disabled backup versions can coexist with the active profile version.
            Mod activeCopy=null,matchingDisabled=null;
            int enabledCount=0;
            for(Mod m:copies){
                if(m.enabled){enabledCount++;activeCopy=m;}
                else if(matchingDisabled==null && hash(m.path).equalsIgnoreCase(digest))matchingDisabled=m;
            }
            if(enabledCount==1)return activeCopy;
            if(enabledCount==0 && matchingDisabled!=null)return matchingDisabled;
            throw new IOException("Multiple copies of "+id+" · keep one active copy before changing this mod");
        }
        void add(Map v,boolean enable)throws Exception{
            String project=str(v,"project_id"),id=str(v,"id");
            String prior=requiredVersions.putIfAbsent(project,id);
            if(prior!=null && !prior.equals(id))throw new IOException("Conflicting versions for "+project);
            if(!visiting.add(id))return;
            try { stage(v,enable,id); } finally { visiting.remove(id); }
        }
        private void stage(Map v,boolean enable,String id)throws Exception{
            if(staged.containsKey(id) && (!enable||active.contains(id)))return;
            if(!list(v.get("game_versions")).contains(version)||!list(v.get("loaders")).contains("fabric"))throw new IOException("Incompatible dependency");
            List fs=list(v.get("files"));Map file=null;
            for(Object o:fs){Map f=map(o);if(str(f,"filename").endsWith(".jar")&&(file==null||Boolean.TRUE.equals(f.get("primary"))))file=f;}
            if(file==null)throw new IOException("Release has no JAR");
            String filename=str(file,"filename"),digest=str(map(file.get("hashes")),"sha512");
            if(filename.startsWith(".")||filename.contains("/")||filename.contains("\\")||filename.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid JAR filename");
            Path tmp=staged.get(id);
            if(tmp==null){tmp=Files.createTempFile(dir,"jar-",".tmp");
            progress="Downloading "+filename;
            HttpURLConnection c=get(str(file,"url"));
            try{if(c.getResponseCode()!=200)throw new IOException("Download HTTP "+c.getResponseCode()+" for "+filename);
                try(InputStream in=c.getInputStream();OutputStream out=Files.newOutputStream(tmp)){copy(in,out,512L<<20);}
            }finally{c.disconnect();}
            progress="Verifying "+filename;
            if(!hash(tmp).equalsIgnoreCase(digest))throw new IOException("Download checksum failed");
            staged.put(id,tmp);}
            Mod downloaded=inspect(tmp);if(downloaded==null)throw new IOException("Missing Fabric metadata");
            Mod old=existing(downloaded.id,digest);
            boolean on=enable || (old!=null&&old.enabled);
            if(on)active.add(id);
            for(Object dep:list(v.get("dependencies"))){
                Map d=map(dep);if(!"required".equals(d.get("dependency_type")))continue;
                Object dv=d.get("version_id");
                Map child=dv instanceof String?map(api("version/"+enc((String)dv))):latest(str(d,"project_id"));
                add(child,on);
            }
            if(old!=null && hash(old.path).equalsIgnoreCase(digest) && old.enabled==on)return;
            Path dest=folder.resolve(filename+(on?"":".disabled"));
            if(old!=null)moves.put(old.path,dir.resolve("backup-"+UUID.randomUUID()));
            moves.put(tmp,dest);count++;
        }
    }
    int installOrUpdate(String project,List<Mod> update)throws Exception{
        Path dir=stagedDir();boolean keep=false;
        try{
            Batch b=new Batch(dir);
            if(project!=null)b.add(latest(project),true);
            for(Mod m:update){
                progress="Checking "+m.title;
                Map known=(Map)api("version_file/"+hash(m.path)+"?algorithm=sha512");
                if(known==null){if(update.size()==1)throw new IOException("This JAR is not indexed on Modrinth");continue;}
                Map next=latest(str(known,"project_id"));
                if(!str(next,"id").equals(str(known,"id")) && str(next,"date_published").compareTo(str(known,"date_published"))>=0)b.add(next,m.enabled);
            }
            try{commit(b.moves);}catch(IOException ex){keep=ex.getSuppressed().length>0;throw ex;}
            return b.count;
        }finally{if(!keep)clean(dir);}
    }
}
