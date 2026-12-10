package dev.bilolib.bobitem.pack;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Publishes only immutable ZIP snapshots, never arbitrary server files. */
public final class ResourcePackHost implements AutoCloseable {
    private final HttpServer server;
    private final ThreadLocal<Boolean> overloaded=new ThreadLocal<>();
    private final ExecutorService executor = new ThreadPoolExecutor(4,4,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(32),r->{Thread t=new Thread(r,"BobItem-PackHTTP");t.setDaemon(true);return t;},(task,pool)->{
        // HttpServer does not expose the exchange to the rejection handler. Run only
        // the short 503 path on its dispatcher, never a full ZIP transfer there.
        if(pool.isShutdown())return;
        overloaded.set(true);try{task.run();}finally{overloaded.remove();}
    });
    private volatile Snapshot current;
    private volatile Snapshot previous;
    public static final class Snapshot {
        private final String hash;private final byte[] bytes;
        private Snapshot(String hash,byte[] bytes){this.hash=hash;this.bytes=bytes;}
        public String hash(){return hash;}
        public byte[] bytes(){return bytes.clone();}
    }

    public ResourcePackHost(String bind, int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(bind, port), 32);
        server.createContext("/bobitem/", this::serve);
        server.setExecutor(executor);
        server.start();
    }

    static Snapshot readSnapshot(Path zip) throws IOException {
        final int limit=64*1024*1024;
        if(Files.size(zip)>limit)throw new IOException("Resource pack exceeds 64 MiB HTTP limit; disable internal hosting to use external delivery");
        byte[] bytes;
        try(var in=Files.newInputStream(zip)){bytes=in.readNBytes(limit+1);}
        if(bytes.length>limit)throw new IOException("Resource pack exceeds 64 MiB HTTP limit");
        String hash;
        try { hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        return new Snapshot(hash,bytes);
    }
    boolean publish(Snapshot next) {
        if (current != null && next.hash().equals(current.hash())) return false;
        previous = current;
        current = next;
        return true;
    }

    public String hash() { return current == null ? null : current.hash(); }

    private void serve(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.getResponseHeaders().set("X-Content-Type-Options","nosniff");
            if(Boolean.TRUE.equals(overloaded.get())){exchange.getResponseHeaders().set("Retry-After","2");exchange.sendResponseHeaders(503,-1);return;}
            String method = exchange.getRequestMethod();
            if (!method.equals("GET") && !method.equals("HEAD")) {
                exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            String path = exchange.getRequestURI().getRawPath();
            Snapshot pack = current;
            if (pack == null || !path.equals("/bobitem/" + pack.hash() + ".zip")) pack = previous;
            if (pack == null || !path.equals("/bobitem/" + pack.hash() + ".zip")) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", "application/zip");
            exchange.getResponseHeaders().set("Cache-Control", "public, max-age=31536000, immutable");
            String etag="\""+pack.hash()+"\"";
            exchange.getResponseHeaders().set("ETag",etag);
            String conditional=exchange.getRequestHeaders().getFirst("If-None-Match");
            if(conditional!=null&&java.util.Arrays.stream(conditional.split(",")).map(String::trim).anyMatch(v->v.equals("*")||v.equals(etag)||v.equals("W/"+etag))){exchange.sendResponseHeaders(304,-1);return;}
            exchange.getResponseHeaders().set("Content-Length", Integer.toString(pack.bytes.length));
            exchange.sendResponseHeaders(200, method.equals("HEAD") ? -1 : pack.bytes.length);
            if (method.equals("GET")) exchange.getResponseBody().write(pack.bytes);
        }
    }

    @Override public void close() { server.stop(0); executor.shutdownNow(); }
}
