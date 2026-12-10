package dev.bilolib.bobitem.api;

import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Version 2 of the trusted-addon API. All calls and completion handlers run on the server thread.
 * Addons must enforce their own player permissions. Do not shade this interface into addons. */
public interface ContentApi {
    enum Kind { ITEM, BLOCK }
    record Entry(Kind kind,String id,String name,boolean ore) {}
    record Field(String key,String value,String hint) {}
    record Draft(Kind kind,String id,String revision,boolean creating,List<Field> fields) {
        public Draft { fields=List.copyOf(fields); }
    }
    record ReloadResult(boolean success,boolean safeToRestore,String message) {}
    int version();
    /** Active definitions only (for giving items). */
    List<Entry> entries(Kind kind);
    /** Includes disabled block definitions, for editing only. */
    List<Entry> editableEntries(Kind kind) throws Exception;
    ItemStack preview(Kind kind,String id);
    Draft edit(Kind kind,String id) throws Exception;
    Draft create(Kind kind,String id) throws Exception;
    CompletableFuture<ReloadResult> save(Draft draft,Map<String,String> changes) throws Exception;
    CompletableFuture<ReloadResult> reload() throws Exception;
    /** Category IDs: items, models, blocks, block-models, armor. */
    List<String> assets(String category) throws Exception;
    String status();
    void backup();
}
