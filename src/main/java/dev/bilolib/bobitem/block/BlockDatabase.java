package dev.bilolib.bobitem.block;

import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/** Single-owner SQLite connection; no Bukkit calls. */
final class BlockDatabase implements AutoCloseable {
    private final Connection db;
    BlockDatabase(Path path) throws Exception {this(path,false);}
    BlockDatabase(Path path,boolean readOnly) throws Exception {
        Class.forName("org.sqlite.JDBC");
        db=DriverManager.getConnection("jdbc:sqlite:"+path.toAbsolutePath());
        try(Statement s=db.createStatement()) {
            s.execute("PRAGMA busy_timeout=5000");
            if(readOnly){s.execute("PRAGMA query_only=ON");return;}
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA synchronous=FULL");
            s.execute("CREATE TABLE IF NOT EXISTS placed (pos TEXT PRIMARY KEY, id TEXT NOT NULL, chunk TEXT NOT NULL DEFAULT '')");
            s.execute("CREATE TABLE IF NOT EXISTS metadata (key TEXT PRIMARY KEY)");
            boolean hasChunk=false;
            try(var rs=s.executeQuery("PRAGMA table_info(placed)")){while(rs.next())if(rs.getString("name").equals("chunk"))hasChunk=true;}
            if(!hasChunk)s.execute("ALTER TABLE placed ADD COLUMN chunk TEXT NOT NULL DEFAULT ''");
            s.execute("CREATE INDEX IF NOT EXISTS placed_chunk ON placed(chunk)");
            s.execute("CREATE INDEX IF NOT EXISTS placed_id ON placed(id)");
            backfillChunks();
        } catch(Exception ex){db.close();throw ex;}
    }
    static String chunkOf(String pos){
        String[] a=pos.split(",",-1);if(a.length!=4)throw new IllegalArgumentException("Invalid position: "+pos);
        return UUID.fromString(a[0])+","+(Integer.parseInt(a[1])>>4)+","+(Integer.parseInt(a[3])>>4);
    }
    private void backfillChunks() throws SQLException {
        while(true){
            List<String> batch=new ArrayList<>();
            try(var s=db.createStatement();var r=s.executeQuery("SELECT pos FROM placed WHERE chunk='' LIMIT 4096")){while(r.next())batch.add(r.getString(1));}
            if(batch.isEmpty())return;
            db.setAutoCommit(false);
            try(var p=db.prepareStatement("UPDATE placed SET chunk=? WHERE pos=?")){
                for(String pos:batch){p.setString(1,chunkOf(pos));p.setString(2,pos);p.addBatch();}p.executeBatch();db.commit();
            }catch(Exception ex){db.rollback();throw ex;}finally{db.setAutoCommit(true);}
        }
    }
    synchronized Map<String,String> readChunk(String chunk)throws SQLException {
        Map<String,String> result=new HashMap<>();
        try(var p=db.prepareStatement("SELECT pos,id FROM placed WHERE chunk=?")){p.setString(1,chunk);try(var r=p.executeQuery()){while(r.next())result.put(r.getString(1),r.getString(2));}}
        return result;
    }
    synchronized Set<String> ids()throws SQLException {
        Set<String> result=new HashSet<>();try(var s=db.createStatement();var r=s.executeQuery("SELECT DISTINCT id FROM placed")){while(r.next())result.add(r.getString(1));}return result;
    }
    synchronized Map<String,String> read() throws SQLException {
        Map<String,String> result=new HashMap<>();
        try(var s=db.createStatement();var r=s.executeQuery("SELECT pos,id FROM placed")) {while(r.next())result.put(r.getString(1),r.getString(2));}
        return result;
    }
    synchronized void migrate(Path legacy) throws Exception {
        try(var s=db.createStatement();var r=s.executeQuery("SELECT key FROM metadata WHERE key='legacy-imported'")){if(r.next())return;}
        Properties p=new Properties();
        if(Files.exists(legacy))try(var in=Files.newInputStream(legacy)){p.load(in);}
        db.setAutoCommit(false);
        try(var insert=db.prepareStatement("INSERT OR IGNORE INTO placed(pos,id,chunk) VALUES (?,?,?)");var s=db.createStatement()) {
            for(String key:p.stringPropertyNames()){
                String[] coords=key.split(",");if(coords.length!=4)throw new IOException("Invalid legacy position: "+key);
                UUID.fromString(coords[0]);for(int i=1;i<4;i++)Integer.parseInt(coords[i]);
                if(!p.getProperty(key).matches("[a-z0-9_-]+"))throw new IOException("Invalid legacy block ID: "+p.getProperty(key));
                insert.setString(1,key);insert.setString(2,p.getProperty(key));insert.setString(3,chunkOf(key));insert.addBatch();}
            insert.executeBatch();s.executeUpdate("INSERT INTO metadata(key) VALUES ('legacy-imported')");db.commit();
        }catch(Exception ex){db.rollback();throw ex;}finally{db.setAutoCommit(true);}
    }
    synchronized void write(Map<String,String> changes) throws SQLException {
        db.setAutoCommit(false);
        try(var put=db.prepareStatement("INSERT INTO placed(pos,id,chunk) VALUES (?,?,?) ON CONFLICT(pos) DO UPDATE SET id=excluded.id,chunk=excluded.chunk");var del=db.prepareStatement("DELETE FROM placed WHERE pos=?")){
            for(var e:changes.entrySet()){
                if(e.getValue()==null){del.setString(1,e.getKey());del.addBatch();}
                else{put.setString(1,e.getKey());put.setString(2,e.getValue());put.setString(3,chunkOf(e.getKey()));put.addBatch();}
            }
            put.executeBatch();del.executeBatch();db.commit();
        }catch(SQLException|RuntimeException ex){db.rollback();throw ex;}finally{db.setAutoCommit(true);}
    }
    synchronized void backup(Path target) throws Exception {
        Path tmp=Files.createTempFile(target.getParent(),"blocks-backup-",".db");Files.delete(tmp);
        try {
            try(var s=db.createStatement()){s.execute("VACUUM INTO '"+tmp.toAbsolutePath().toString().replace("'","''")+"'");}
            try{Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException ex){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    synchronized String integrity() throws SQLException {
        try(var s=db.createStatement();var r=s.executeQuery("PRAGMA quick_check")){var result=new ArrayList<String>();while(r.next())result.add(r.getString(1));return String.join("; ",result);}
    }
    public synchronized void close() throws SQLException {db.close();}
}
