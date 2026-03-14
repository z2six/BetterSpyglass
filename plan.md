Spyglass Far-Chunk Streaming Plan
Goal

Make the spyglass able to show real distant terrain by having the server temporarily stream extra chunks to the client while the player is scoped.

Core idea

Do not treat this as increased render distance.
Treat it as a temporary directional chunk streaming system tied to active spyglass use.

How it works

Detect when a player is actively using a spyglass.

Compute a narrow cone/frustum based on the player’s camera direction.

Select distant chunks inside that cone, beyond normal watch distance.

Prioritize chunks closest to the center of the scope view.

Stream only a small number of chunks per tick to that player.

Stop immediately when the player unscopes or looks somewhere else.

Important rules

Directional, not spherical
Never expand visibility in a full radius around the player.

Strict budget
Hard-cap:

chunks sent per tick,

total active spyglass chunks,

optional chunk generation allowance.

Short-lived
Spyglass-streamed chunks should expire quickly after unscoping.

Prefer existing terrain first
First version should prioritize already-generated chunks to reduce lag.

Server responsibilities

Track scoped state.

Build and maintain a temporary spyglass watch-set per player.

Queue extra chunk sends under a strict per-tick budget.

Remove streamed chunks when no longer needed.

Client responsibilities

Accept real chunk data normally.

Keep those chunks visible while scoped.

Drop or forget them quickly after the stream ends.

Performance strategy

Keep the system cheap by:

only running while scoped,

only streaming in a narrow forward cone,

only sending a few chunks at a time,

preferring generated chunks before forcing new generation.

Scope for v1

Build the first version around:

spyglass detection,

cone-based chunk selection,

server-to-client chunk streaming,

aggressive cleanup,

no or minimal forced world generation.

Main risk

The dangerous part is on-demand generation of unexplored far terrain.
That can become expensive fast, so it should be heavily limited or excluded in the first iteration.

Practical summary

The correct design is:

“While scoped, the server grants the player a small temporary directional stream of real chunks.”

That gives the spyglass actual far-terrain usefulness without turning it into full high-radius render distance.