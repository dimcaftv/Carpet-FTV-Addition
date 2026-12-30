# Carpet FTV Addition

Because why not

## Rules:

### fakePlayerAnnounceAdvancements

* Type: `Boolean`
* Default value: `true`
* Categories: `FTV`

### consoleLogAdvancements
* Type: `Boolean`
* Default value: `true`
* Categories: `FTV`

### advancementAnnouncementThreshold

* Type: `Integer`
* Default value: `0`
* Categories: `FTV`

### antiBambooCrash

* Type: `Boolean`
* Default value: `false`
* Categories: `FTV`

## Commands

### `/regen`

* `/regen` — regenerates the chunk at the command source position.
* `/regen <from> <to>` — regenerates all chunks covering the rectangle. All chunks in the area must be loaded.

### `/regenfull`

Fully regenerates chunks on the next ticks by generating fresh chunk data from scratch (including structures, biomes,
block entities, entities and POIs) and replacing the live chunk in place. Requires permission level 3 (admin); one job
at a time and all target chunks must be loaded. Works with c2me's rewritten chunk system when present and with the
vanilla chunk system otherwise.

* `/regenfull` — regenerates the chunk at the command source position.
* `/regenfull <from> <to>` — regenerates all chunks covering the rectangle.

### `/chunkdelete`

Deletes chunks by inhabited time on the next server start, before the world is loaded.
Requires permission level 3 (admin).

* `/chunkdelete queue <ticks> [radius]` — scans region files of the current dimension and queues chunks with
  `InhabitedTime < ticks`. Chunks with saved tickets (force-loaded, portals, etc.) are skipped. Optional `radius` (in
  blocks) excludes chunks intersecting the square `[-radius, radius]` around block coordinates 0,0 from scanning.
  Blocks the server while scanning.
* `/chunkdelete list` — shows queued chunk counts per dimension.
* `/chunkdelete clear` — clears the pending list.

The pending list is stored in `<world>/carpet_ftv_addition/pending_chunk_deletes.json`. On startup the listed chunks are
removed from the `entities`, `poi` and `region` files (region last); region files left with no chunks are deleted. Maps,
raids, structure references in neighbouring
chunks and player data are not cleaned; chunks with tickets are never deleted.