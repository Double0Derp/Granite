package dev.granite.old.ahead;

/** On WorldChunk: light at its border depends on the chunks around it, which only the main thread may look at. */
public interface Unlit { void granite$lightBorder(); }
