# Carpet FTV Addition

Because why not

## Rules:

### fakePlayerAnnounceAdvancements


* Type: `Boolean`
* Default value: `true`
* Description: Announces advancements completed by fake players in chat. When disabled, fake player advancement messages
  are suppressed.

### consoleLogAdvancements

* Type: `Boolean`
* Default value: `true`
* Description: Logs advancement announcements to the server console. When disabled, vanilla advancement messages are no
  longer written to the console.

### advancementAnnouncementThreshold

* Type: `Integer`
* Default value: `0`
* Description: Minimum number of obtained advancements required before a player's new advancements are announced in
  chat. Works with the `bac_advancements` scoreboard objective (BACAP); `0` disables the threshold.

### antiBambooCrash

* Type: `Boolean`
* Default value: `false`
* Description: Prevents bone meal from crashing the server when growing bamboo at the world height limit. Bamboo cannot
  be bonemealed or grown further when there is no room above it.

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
* `/chunkdelete queue <ticks> <from> <to>` — same as `queue`, but only scans chunks inside the rectangle between
  column positions `from` and `to` (like `/regen`).
* `/chunkdelete queue <from> <to>` — queues every existing chunk inside the rectangle without filtering by
  `InhabitedTime`; chunks with saved tickets are still skipped.
* `/chunkdelete list` — shows queued chunk counts per dimension.
* `/chunkdelete clear` — clears the pending list.

The pending list is stored in `<world>/carpet_ftv_addition/pending_chunk_deletes.json`. On startup the listed chunks are
removed from the `entities`, `poi` and `region` files (region last); region files left with no chunks are deleted. Maps,
raids, structure references in neighbouring
chunks and player data are not cleaned; chunks with tickets are never deleted.