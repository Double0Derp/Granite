package dev.granite.old;

/** Added to the server's chunk cache. */
public interface ServerChunks {
    ChunkTable granite$table();
    /** null when loading ahead is off */
    ChunkAhead granite$ahead();
}
