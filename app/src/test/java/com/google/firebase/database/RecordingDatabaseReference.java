package com.google.firebase.database;

import com.google.firebase.database.core.Path;
import com.google.firebase.database.snapshot.IndexedNode;
import com.google.firebase.database.snapshot.NodeUtilities;
import java.util.*;

/** Replaces only Firebase transport; production listeners and SDK snapshot parsing remain real. */
public final class RecordingDatabaseReference extends DatabaseReference {
    public final Map<String, RecordingDatabaseReference> children = new LinkedHashMap<>();
    public final List<ValueEventListener> listeners = new ArrayList<>();
    public int attached, removed;
    public boolean synced;
    private final String location;

    public RecordingDatabaseReference() { this("live_data"); }
    private RecordingDatabaseReference(String location) {
        super(null, new Path(location));
        this.location = location;
    }
    @Override public DatabaseReference child(String name) {
        return children.computeIfAbsent(name, key -> new RecordingDatabaseReference(location + "/" + key));
    }
    @Override public void keepSynced(boolean enabled) { synced = enabled; }
    @Override public ValueEventListener addValueEventListener(ValueEventListener listener) {
        attached++;
        listeners.add(listener);
        return listener;
    }
    @Override public void addListenerForSingleValueEvent(ValueEventListener listener) {
        addValueEventListener(listener);
    }
    @Override public void removeEventListener(ValueEventListener listener) {
        if (listeners.remove(listener)) removed++;
    }
    public void emit(Object value) {
        DataSnapshot snapshot = new DataSnapshot(this, IndexedNode.from(NodeUtilities.NodeFromJSON(value)));
        for (ValueEventListener listener : new ArrayList<>(listeners)) listener.onDataChange(snapshot);
    }
    public void fail() {
        for (ValueEventListener listener : new ArrayList<>(listeners))
            listener.onCancelled(DatabaseError.fromCode(DatabaseError.PERMISSION_DENIED));
    }
}
