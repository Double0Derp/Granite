package dev.granite.old;

/** On ServerChunkCache: its fast table (null when switched off) and what is prepared ahead for it. */
public interface ChunkLookup {
    ChunkTable granite$table();
    dev.granite.old.ahead.Ahead granite$ahead();
}
