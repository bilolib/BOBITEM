package dev.bilolib.bobitem.pack;

import java.util.Objects;
/** Main-thread state machine: only successful publication acknowledges an asset revision. */
final class ReloadTracker<T> {
    private T applied,pending,attempted;
    private long retryAt;
    void reset(T revision){applied=revision;pending=null;attempted=null;retryAt=0;}
    boolean observe(T revision,long now){
        if(attempted!=null)return false;
        if(Objects.equals(revision,applied)){pending=null;return false;}
        if(!Objects.equals(revision,pending)){pending=revision;return false;}
        if(now<retryAt)return false;
        attempted=revision;return true;
    }
    void complete(boolean success,long now){
        if(attempted==null)return;
        if(success){applied=attempted;pending=null;retryAt=0;}
        else retryAt=now+java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        attempted=null;
    }
}
