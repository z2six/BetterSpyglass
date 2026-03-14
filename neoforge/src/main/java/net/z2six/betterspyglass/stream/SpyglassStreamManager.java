package net.z2six.betterspyglass.stream;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class SpyglassStreamManager {
    private static final int MAX_FOCUS_DISTANCE_CHUNKS = 500;
    private static final int MAX_FALLBACK_SCAN_CHUNKS = 96;
    private static final int SCOPED_VIEW_RADIUS_CHUNKS = 5;
    private static final int REMOTE_CHUNK_CACHE_RADIUS_CHUNKS = SCOPED_VIEW_RADIUS_CHUNKS + 2;
    private static final int CENTER_SYNC_WARMUP_TICKS = 5;
    private static final int FOCUS_JITTER_TOLERANCE_CHUNKS = 2;
    private static final int MAX_ACTIVE_EXTRA_CHUNKS = (SCOPED_VIEW_RADIUS_CHUNKS * 2 + 1) * (SCOPED_VIEW_RADIUS_CHUNKS * 2 + 1);
    private static final int MAX_CHUNKS_TO_PREPARE_PER_TICK = 12;
    private static final int MAX_CHUNKS_TO_SEND_PER_TICK = 16;
    private static final int MAX_DEBUG_CHUNKS = 6;
    private static final double RAY_STEP_BLOCKS = 8.0;
    private static final double REMOTE_CAMERA_STANDOFF_BLOCKS = 24.0;
    private static final double MIN_ALIGNMENT = Math.cos(Math.toRadians(6.0));
    private static final double KEEP_FOCUS_ALIGNMENT = Math.cos(Math.toRadians(4.5));
    private static final TicketType<ChunkPos> SPYGLASS_TICKET = TicketType.create("betterspyglass_stream", Comparator.comparingLong(ChunkPos::toLong));
    private static final Map<UUID, PlayerStreamState> PLAYER_STATES = new HashMap<>();
    private static final Map<net.minecraft.resources.ResourceKey<Level>, Map<Long, java.util.concurrent.CompletableFuture<Boolean>>> GENERATED_CHUNK_CACHE = new HashMap<>();

    private SpyglassStreamManager() {}

    public static void onServerTick(ServerTickEvent.Post event) {
        Set<UUID> seenPlayers = new HashSet<>();
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            seenPlayers.add(player.getUUID());
            if (shouldStream(player)) {
                updatePlayerStream(player);
            } else {
                clearPlayerStream(player, true);
            }
        }

        List<UUID> stalePlayers = new ArrayList<>();
        for (UUID playerId : PLAYER_STATES.keySet()) {
            if (!seenPlayers.contains(playerId)) {
                stalePlayers.add(playerId);
            }
        }

        for (UUID stalePlayer : stalePlayers) {
            PlayerStreamState state = PLAYER_STATES.remove(stalePlayer);
            if (state != null && state.dimension != null) {
                ServerLevel level = event.getServer().getLevel(state.dimension);
                if (level != null) {
                    removeTickets(level, state.activeChunks);
                }
            }
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerStream(player, false);
            BetterSpyglassChunkTracking.clearClientState(player);
        }
    }

    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerStream(player, true);
        }
    }

    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerStream(player, true);
        }
    }

    public static ChunkTrackingView getTrackingView(ServerPlayer player, int serverViewDistance) {
        PlayerStreamState state = PLAYER_STATES.get(player.getUUID());
        ChunkTrackingView vanillaView = BetterSpyglassChunkTracking.buildVanillaView(player, serverViewDistance);
        if (state == null || !state.remoteViewportActive || state.activeChunks.isEmpty()) {
            return vanillaView;
        }

        return BetterSpyglassChunkTracking.extendView(vanillaView, state.activeChunks);
    }

    public static boolean hasCustomTracking(ServerPlayer player) {
        PlayerStreamState state = PLAYER_STATES.get(player.getUUID());
        return state != null && state.remoteViewportActive;
    }

    public static ChunkPos getClientChunkCenter(ServerPlayer player) {
        PlayerStreamState state = PLAYER_STATES.get(player.getUUID());
        if (state == null || !state.remoteViewportActive || state.focusChunk == Long.MIN_VALUE) {
            return player.chunkPosition();
        }

        return new ChunkPos(state.focusChunk);
    }

    public static int getClientChunkCacheRadius(ServerPlayer player, int serverViewDistance) {
        PlayerStreamState state = PLAYER_STATES.get(player.getUUID());
        int normalViewDistance = Mth.clamp(player.requestedViewDistance(), 2, serverViewDistance);
        if (state == null || !state.remoteViewportActive) {
            return normalViewDistance;
        }

        return Math.max(normalViewDistance, state.lastChunkCacheRadius);
    }

    private static boolean shouldStream(ServerPlayer player) {
        return player.isAlive() && player.isScoping() && player.getUseItem().is(Items.SPYGLASS);
    }

    private static void updatePlayerStream(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        int serverViewDistance = player.server.getPlayerList().getViewDistance();
        int normalViewDistance = Mth.clamp(player.requestedViewDistance(), 2, serverViewDistance);
        PlayerStreamState state = PLAYER_STATES.computeIfAbsent(player.getUUID(), ignored -> new PlayerStreamState());

        if (state.dimension != null && state.dimension != level.dimension()) {
            ServerLevel previousLevel = player.server.getLevel(state.dimension);
            if (previousLevel != null) {
                removeTickets(previousLevel, state.activeChunks);
            }
            state.activeChunks.clear();
            state.sentChunks.clear();
        }

        state.dimension = level.dimension();
        state.lastPlayerChunk = player.chunkPosition();

        FocusSelection focusSelection = determineFocusSelection(player, level, normalViewDistance);
        focusSelection = stabilizeFocusSelection(player, level, normalViewDistance, state, focusSelection);
        boolean remoteViewportActive = isRemoteViewportActive(focusSelection, normalViewDistance);
        LongOpenHashSet desiredChunks = new LongOpenHashSet();
        LongArrayList orderedDesiredChunks = new LongArrayList();
        LongArrayList debugChunks = new LongArrayList();
        int pendingChunkScans = focusSelection.pendingChunks();
        int unavailableChunks = focusSelection.unavailableChunks();
        Vec3 remoteCameraPosition = null;

        if (focusSelection.focusChunk() != null) {
            state.focusChunk = focusSelection.focusChunk().toLong();
        } else {
            state.focusChunk = Long.MIN_VALUE;
        }

        if (remoteViewportActive && focusSelection.focusChunk() != null) {
            List<WindowChunk> focusWindow = collectFocusWindow(focusSelection.focusChunk());
            for (WindowChunk windowChunk : focusWindow) {
                ProbeStatus probeStatus = probeChunk(level, windowChunk.chunkPos());
                if (probeStatus == ProbeStatus.READY) {
                    long packedChunkPos = windowChunk.chunkPos().toLong();
                    desiredChunks.add(packedChunkPos);
                    orderedDesiredChunks.add(packedChunkPos);
                    if (debugChunks.size() < MAX_DEBUG_CHUNKS) {
                        debugChunks.add(packedChunkPos);
                    }
                } else if (probeStatus == ProbeStatus.PENDING) {
                    pendingChunkScans++;
                } else {
                    unavailableChunks++;
                }
            }
            remoteCameraPosition = computeRemoteCameraPosition(player, level, focusSelection);
        }

        updateTickets(level, state.activeChunks, desiredChunks);
        state.activeChunks.clear();
        state.activeChunks.addAll(desiredChunks);
        state.orderedActiveChunks.clear();
        state.orderedActiveChunks.addAll(orderedDesiredChunks);
        state.remoteViewportActive = remoteViewportActive;
        long currentFocusChunk = state.focusChunk;
        if (state.lastSyncedFocusChunk != currentFocusChunk || state.lastRemoteViewportActive != remoteViewportActive) {
            state.sentChunks.clear();
            state.centerSyncWarmupTicks = CENTER_SYNC_WARMUP_TICKS;
            state.lastSyncedFocusChunk = currentFocusChunk;
        } else {
            state.sentChunks.removeIf(packedChunkPos -> !desiredChunks.contains(packedChunkPos));
        }

        state.lastNormalViewDistance = normalViewDistance;
        state.lastCandidateCount = focusSelection.rayChunkCount();
        state.lastPendingChunkScans = pendingChunkScans;
        state.lastUnavailableChunks = unavailableChunks;
        state.lastDirectSentChunks = 0;
        state.lastFocusDistanceChunks = focusSelection.focusDistanceChunks();
        state.lastAimBlock = formatBlock(focusSelection.aimBlock());
        state.lastAimChunk = focusSelection.aimChunk() == null ? "none" : formatChunk(focusSelection.aimChunk());
        state.lastRemoteCameraPosition = remoteCameraPosition;
        state.debugChunks.clear();
        state.debugChunks.addAll(debugChunks);
        state.lastRemoteViewportActive = remoteViewportActive;

        int scopedRenderDistance = remoteViewportActive ? computeScopedRenderDistance(normalViewDistance) : normalViewDistance;
        BetterSpyglassChunkTracking.syncClientChunkCacheRadius(player, scopedRenderDistance);
        if (state.lastChunkCacheRadius != scopedRenderDistance) {
            state.sentChunks.clear();
            state.centerSyncWarmupTicks = Math.max(state.centerSyncWarmupTicks, CENTER_SYNC_WARMUP_TICKS);
        }
        state.lastChunkCacheRadius = scopedRenderDistance;

        BetterSpyglassChunkTracking.syncClientChunkCacheCenter(player, getClientChunkCenter(player));

        PacketDistributor.sendToPlayer(player, buildDebugPayload(state, true));

        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        ChunkTrackingView desiredView = remoteViewportActive
            ? BetterSpyglassChunkTracking.extendView(BetterSpyglassChunkTracking.buildVanillaView(player, serverViewDistance), state.activeChunks)
            : BetterSpyglassChunkTracking.buildVanillaView(player, serverViewDistance);
        BetterSpyglassChunkTracking.apply(player, chunkMap, desiredView);

        int directSentChunks = 0;
        if (!remoteViewportActive) {
            state.centerSyncWarmupTicks = 0;
        } else if (state.centerSyncWarmupTicks > 0) {
            state.centerSyncWarmupTicks--;
        } else {
            int preparedChunks = 0;
            for (int i = 0; i < state.orderedActiveChunks.size() && preparedChunks < MAX_CHUNKS_TO_PREPARE_PER_TICK; i++) {
                ChunkPos chunkPos = new ChunkPos(state.orderedActiveChunks.getLong(i));
                if (chunkMap.getChunkToSend(chunkPos.toLong()) == null) {
                    prepareChunkForStreaming(level, chunkPos);
                    preparedChunks++;
                }
            }

            for (int i = 0; i < state.orderedActiveChunks.size() && directSentChunks < MAX_CHUNKS_TO_SEND_PER_TICK; i++) {
                long packedChunkPos = state.orderedActiveChunks.getLong(i);
                if (state.sentChunks.contains(packedChunkPos)) {
                    continue;
                }

                ChunkPos chunkPos = new ChunkPos(packedChunkPos);
                if (BetterSpyglassChunkTracking.sendChunkNowIfReady(player, level, chunkMap, chunkPos)) {
                    state.sentChunks.add(packedChunkPos);
                    directSentChunks++;
                }
            }
        }

        state.lastDirectSentChunks = directSentChunks;
    }

    private static FocusSelection determineFocusSelection(ServerPlayer player, ServerLevel level, int normalViewDistance) {
        Vec3 eyePosition = player.getEyePosition();
        Vec3 lookVector = player.getViewVector(1.0F);
        double lookLength = lookVector.length();
        if (lookLength < 1.0E-4) {
            return FocusSelection.empty();
        }

        Vec3 normalizedLook = lookVector.scale(1.0 / lookLength);
        AimSnapshot aimSnapshot = captureAimSnapshot(player, level, eyePosition, normalizedLook);
        if (aimSnapshot.hitBlock()) {
            int focusDistanceChunks = chebyshevDistance(player.chunkPosition(), aimSnapshot.chunkPos());
            if (focusDistanceChunks <= MAX_FOCUS_DISTANCE_CHUNKS) {
                return new FocusSelection(
                    aimSnapshot.chunkPos(),
                    0,
                    0,
                    0,
                    focusDistanceChunks,
                    aimSnapshot.blockPos(),
                    aimSnapshot.chunkPos()
                );
            }
        }

        LongOpenHashSet visitedChunks = new LongOpenHashSet();
        ChunkPos focusChunk = null;
        int pendingChunks = 0;
        int unavailableChunks = 0;
        int rayChunkCount = 0;
        int minFocusDistanceChunks = normalViewDistance + 1;
        double startDistanceBlocks = minFocusDistanceChunks * 16.0;
        double maxDistanceBlocks = MAX_FOCUS_DISTANCE_CHUNKS * 16.0;

        for (double distance = startDistanceBlocks; distance <= maxDistanceBlocks; distance += RAY_STEP_BLOCKS) {
            double sampleX = eyePosition.x + normalizedLook.x * distance;
            double sampleY = eyePosition.y + normalizedLook.y * distance;
            double sampleZ = eyePosition.z + normalizedLook.z * distance;
            BlockPos sampleBlockPos = BlockPos.containing(sampleX, sampleY, sampleZ);
            ChunkPos chunkPos = new ChunkPos(sampleBlockPos);
            long packedChunkPos = chunkPos.toLong();
            if (!visitedChunks.add(packedChunkPos)) {
                continue;
            }

            rayChunkCount++;
            ProbeStatus probeStatus = probeChunk(level, chunkPos);
            if (probeStatus == ProbeStatus.READY) {
                focusChunk = chunkPos;
            } else if (probeStatus == ProbeStatus.PENDING) {
                pendingChunks++;
            } else {
                unavailableChunks++;
            }
        }

        if (focusChunk == null) {
            List<CandidateChunk> fallbackCandidates = collectFallbackCandidates(player, minFocusDistanceChunks);
            for (CandidateChunk candidate : fallbackCandidates) {
                ProbeStatus probeStatus = probeChunk(level, candidate.chunkPos());
                if (probeStatus == ProbeStatus.READY) {
                    focusChunk = candidate.chunkPos();
                    break;
                } else if (probeStatus == ProbeStatus.PENDING) {
                    pendingChunks++;
                } else {
                    unavailableChunks++;
                }
            }
        }

        if (focusChunk == null) {
            return new FocusSelection(null, rayChunkCount, pendingChunks, unavailableChunks, 0, aimSnapshot.blockPos(), aimSnapshot.chunkPos());
        }

        ChunkPos playerChunk = player.chunkPosition();
        int focusDistanceChunks = Math.max(Math.abs(focusChunk.x - playerChunk.x), Math.abs(focusChunk.z - playerChunk.z));
        return new FocusSelection(focusChunk, rayChunkCount, pendingChunks, unavailableChunks, focusDistanceChunks, aimSnapshot.blockPos(), aimSnapshot.chunkPos());
    }

    private static FocusSelection stabilizeFocusSelection(
        ServerPlayer player,
        ServerLevel level,
        int normalViewDistance,
        PlayerStreamState state,
        FocusSelection proposedSelection
    ) {
        if (state.focusChunk == Long.MIN_VALUE) {
            return proposedSelection;
        }

        ChunkPos currentFocus = new ChunkPos(state.focusChunk);
        if (!isFocusChunkUsable(player, level, currentFocus, normalViewDistance)) {
            return proposedSelection;
        }

        if (proposedSelection.focusChunk() == null) {
            int focusDistanceChunks = chebyshevDistance(player.chunkPosition(), currentFocus);
            return new FocusSelection(
                currentFocus,
                proposedSelection.rayChunkCount(),
                proposedSelection.pendingChunks(),
                proposedSelection.unavailableChunks(),
                focusDistanceChunks,
                proposedSelection.aimBlock(),
                proposedSelection.aimChunk()
            );
        }

        if (chebyshevDistance(currentFocus, proposedSelection.focusChunk()) <= FOCUS_JITTER_TOLERANCE_CHUNKS) {
            int focusDistanceChunks = chebyshevDistance(player.chunkPosition(), currentFocus);
            return new FocusSelection(
                currentFocus,
                proposedSelection.rayChunkCount(),
                proposedSelection.pendingChunks(),
                proposedSelection.unavailableChunks(),
                focusDistanceChunks,
                proposedSelection.aimBlock(),
                proposedSelection.aimChunk()
            );
        }

        return proposedSelection;
    }

    private static List<CandidateChunk> collectFallbackCandidates(ServerPlayer player, int minFocusDistanceChunks) {
        ChunkPos playerChunk = player.chunkPosition();
        Vec3 lookVector = player.getViewVector(1.0F);
        double lookLength = Math.sqrt(lookVector.x * lookVector.x + lookVector.z * lookVector.z);
        if (lookLength < 1.0E-4) {
            return List.of();
        }

        double lookX = lookVector.x / lookLength;
        double lookZ = lookVector.z / lookLength;
        List<CandidateChunk> candidates = new ArrayList<>();

        int fallbackScanRange = Math.min(MAX_FOCUS_DISTANCE_CHUNKS, MAX_FALLBACK_SCAN_CHUNKS);
        for (int chunkXOffset = -fallbackScanRange; chunkXOffset <= fallbackScanRange; chunkXOffset++) {
            for (int chunkZOffset = -fallbackScanRange; chunkZOffset <= fallbackScanRange; chunkZOffset++) {
                int chunkDistance = Math.max(Math.abs(chunkXOffset), Math.abs(chunkZOffset));
                if (chunkDistance < minFocusDistanceChunks || chunkDistance > fallbackScanRange) {
                    continue;
                }

                ChunkPos chunkPos = new ChunkPos(playerChunk.x + chunkXOffset, playerChunk.z + chunkZOffset);
                double toChunkX = chunkPos.getMiddleBlockX() - player.getX();
                double toChunkZ = chunkPos.getMiddleBlockZ() - player.getZ();
                double distanceSquared = toChunkX * toChunkX + toChunkZ * toChunkZ;
                if (distanceSquared < 1.0) {
                    continue;
                }

                double alignment = (toChunkX * lookX + toChunkZ * lookZ) / Math.sqrt(distanceSquared);
                if (alignment < MIN_ALIGNMENT) {
                    continue;
                }

                candidates.add(new CandidateChunk(chunkPos, alignment, distanceSquared));
            }
        }

        candidates.sort(
            Comparator.comparingDouble(CandidateChunk::alignment).reversed().thenComparingDouble(CandidateChunk::distanceSquared)
        );
        return candidates;
    }

    private static boolean isFocusChunkUsable(ServerPlayer player, ServerLevel level, ChunkPos focusChunk, int normalViewDistance) {
        int focusDistanceChunks = chebyshevDistance(player.chunkPosition(), focusChunk);
        if (focusDistanceChunks <= normalViewDistance || focusDistanceChunks > MAX_FOCUS_DISTANCE_CHUNKS) {
            return false;
        }

        Vec3 lookVector = player.getViewVector(1.0F);
        double lookLength = Math.sqrt(lookVector.x * lookVector.x + lookVector.z * lookVector.z);
        if (lookLength < 1.0E-4) {
            return false;
        }

        double lookX = lookVector.x / lookLength;
        double lookZ = lookVector.z / lookLength;
        double toChunkX = focusChunk.getMiddleBlockX() - player.getX();
        double toChunkZ = focusChunk.getMiddleBlockZ() - player.getZ();
        double distanceSquared = toChunkX * toChunkX + toChunkZ * toChunkZ;
        if (distanceSquared < 1.0) {
            return false;
        }

        double alignment = (toChunkX * lookX + toChunkZ * lookZ) / Math.sqrt(distanceSquared);
        if (alignment < KEEP_FOCUS_ALIGNMENT) {
            return false;
        }

        return probeChunk(level, focusChunk) == ProbeStatus.READY;
    }

    private static int chebyshevDistance(ChunkPos first, ChunkPos second) {
        return Math.max(Math.abs(first.x - second.x), Math.abs(first.z - second.z));
    }

    private static List<WindowChunk> collectFocusWindow(ChunkPos focusChunk) {
        List<WindowChunk> windowChunks = new ArrayList<>(MAX_ACTIVE_EXTRA_CHUNKS);
        for (int chunkXOffset = -SCOPED_VIEW_RADIUS_CHUNKS; chunkXOffset <= SCOPED_VIEW_RADIUS_CHUNKS; chunkXOffset++) {
            for (int chunkZOffset = -SCOPED_VIEW_RADIUS_CHUNKS; chunkZOffset <= SCOPED_VIEW_RADIUS_CHUNKS; chunkZOffset++) {
                ChunkPos chunkPos = new ChunkPos(focusChunk.x + chunkXOffset, focusChunk.z + chunkZOffset);
                int chebyshevDistance = Math.max(Math.abs(chunkXOffset), Math.abs(chunkZOffset));
                int distanceSquared = chunkXOffset * chunkXOffset + chunkZOffset * chunkZOffset;
                windowChunks.add(new WindowChunk(chunkPos, chebyshevDistance, distanceSquared));
            }
        }

        windowChunks.sort(
            Comparator.comparingInt(WindowChunk::chebyshevDistance).thenComparingInt(WindowChunk::distanceSquared)
        );
        return windowChunks;
    }

    private static ProbeStatus probeChunk(ServerLevel level, ChunkPos chunkPos) {
        if (level.getChunkSource().chunkMap.getChunkToSend(chunkPos.toLong()) != null) {
            return ProbeStatus.READY;
        }

        java.util.concurrent.CompletableFuture<Boolean> probe = GENERATED_CHUNK_CACHE.computeIfAbsent(level.dimension(), ignored -> new HashMap<>())
            .computeIfAbsent(chunkPos.toLong(), ignored -> createGenerationProbe(level, chunkPos));

        if (!probe.isDone()) {
            return ProbeStatus.PENDING;
        }

        return probe.getNow(Boolean.FALSE) ? ProbeStatus.READY : ProbeStatus.ABSENT;
    }

    private static java.util.concurrent.CompletableFuture<Boolean> createGenerationProbe(ServerLevel level, ChunkPos chunkPos) {
        CollectFields collector = new CollectFields(new FieldSelector(IntTag.TYPE, "DataVersion"));
        return level.getChunkSource()
            .chunkScanner()
            .scanChunk(chunkPos, collector)
            .handle((ignored, throwable) -> throwable == null && collector.getMissingFieldCount() == 0);
    }

    private static void updateTickets(ServerLevel level, LongSet previousChunks, LongSet desiredChunks) {
        LongIterator previousIterator = previousChunks.iterator();
        while (previousIterator.hasNext()) {
            long packedChunkPos = previousIterator.nextLong();
            if (!desiredChunks.contains(packedChunkPos)) {
                ChunkPos chunkPos = new ChunkPos(packedChunkPos);
                level.getChunkSource().removeRegionTicket(SPYGLASS_TICKET, chunkPos, 0, chunkPos);
            }
        }

        LongIterator desiredIterator = desiredChunks.iterator();
        while (desiredIterator.hasNext()) {
            long packedChunkPos = desiredIterator.nextLong();
            if (!previousChunks.contains(packedChunkPos)) {
                ChunkPos chunkPos = new ChunkPos(packedChunkPos);
                level.getChunkSource().addRegionTicket(SPYGLASS_TICKET, chunkPos, 0, chunkPos);
            }
        }
    }

    private static void removeTickets(ServerLevel level, LongSet chunkPositions) {
        LongIterator iterator = chunkPositions.iterator();
        while (iterator.hasNext()) {
            ChunkPos chunkPos = new ChunkPos(iterator.nextLong());
            level.getChunkSource().removeRegionTicket(SPYGLASS_TICKET, chunkPos, 0, chunkPos);
        }
    }

    private static void clearPlayerStream(ServerPlayer player, boolean sendInactivePayload) {
        PlayerStreamState state = PLAYER_STATES.remove(player.getUUID());
        if (state == null) {
            return;
        }

        ServerLevel ticketLevel = state.dimension == null ? null : player.server.getLevel(state.dimension);
        if (ticketLevel != null) {
            removeTickets(ticketLevel, state.activeChunks);
        }

        BetterSpyglassChunkTracking.clearClientState(player);
        int normalViewDistance = Mth.clamp(player.requestedViewDistance(), 2, player.server.getPlayerList().getViewDistance());
        if (state.lastChunkCacheRadius != normalViewDistance) {
            BetterSpyglassChunkTracking.syncClientChunkCacheRadius(player, normalViewDistance);
        }
        BetterSpyglassChunkTracking.syncClientChunkCacheCenter(player, player.chunkPosition());

        ChunkMap chunkMap = player.serverLevel().getChunkSource().chunkMap;
        BetterSpyglassChunkTracking.apply(
            player,
            chunkMap,
            BetterSpyglassChunkTracking.buildVanillaView(player, player.server.getPlayerList().getViewDistance())
        );

        if (sendInactivePayload) {
            PacketDistributor.sendToPlayer(
                player,
                new SpyglassDebugPayload(
                    false,
                    false,
                    normalViewDistance,
                    MAX_FOCUS_DISTANCE_CHUNKS,
                    normalViewDistance,
                    player.chunkPosition().x,
                    player.chunkPosition().z,
                    normalViewDistance,
                    Integer.MIN_VALUE,
                    Integer.MIN_VALUE,
                    Integer.MIN_VALUE,
                    Double.NaN,
                    Double.NaN,
                    Double.NaN,
                    List.of("BetterSpyglass Debug", "Zooming: no")
                )
            );
        }
    }

    private static boolean isRemoteViewportActive(FocusSelection focusSelection, int normalViewDistance) {
        return focusSelection.focusChunk() != null && focusSelection.focusDistanceChunks() > normalViewDistance;
    }

    private static SpyglassDebugPayload buildDebugPayload(PlayerStreamState state, boolean active) {
        List<String> lines = new ArrayList<>();
        lines.add("BetterSpyglass Debug");
        lines.add("Zooming: " + (active ? "yes" : "no"));
        lines.add("Remote viewport: " + (state.remoteViewportActive ? "yes" : "no"));
        lines.add("Focus: " + (state.focusChunk == Long.MIN_VALUE ? "none" : formatChunk(new ChunkPos(state.focusChunk))) + " | Focus distance: " + state.lastFocusDistanceChunks);
        lines.add("Aim block: " + state.lastAimBlock + " | Aim chunk: " + state.lastAimChunk);
        lines.add("Active chunks: " + state.activeChunks.size() + " / " + MAX_ACTIVE_EXTRA_CHUNKS);
        lines.add("Ray chunks: " + state.lastCandidateCount + " | Pending scans: " + state.lastPendingChunkScans);
        lines.add("Unavailable: " + state.lastUnavailableChunks + " | Direct sent: " + state.lastDirectSentChunks);
        lines.add("Target window radius: " + SCOPED_VIEW_RADIUS_CHUNKS + " | Focus max range: " + MAX_FOCUS_DISTANCE_CHUNKS + " chunks");
        lines.add("Chunk cache radius: " + state.lastChunkCacheRadius);
        lines.add("Chunk cache center: " + formatChunk(state.remoteViewportActive && state.focusChunk != Long.MIN_VALUE ? new ChunkPos(state.focusChunk) : state.lastPlayerChunk));
        lines.add("Center warmup: " + state.centerSyncWarmupTicks);
        if (state.lastRemoteCameraPosition != null) {
            lines.add(
                "Remote camera: "
                    + Mth.floor(state.lastRemoteCameraPosition.x) + ","
                    + Mth.floor(state.lastRemoteCameraPosition.y) + ","
                    + Mth.floor(state.lastRemoteCameraPosition.z)
            );
        }

        if (!state.debugChunks.isEmpty()) {
            StringBuilder builder = new StringBuilder("Streaming: ");
            for (int i = 0; i < state.debugChunks.size(); i++) {
                if (i > 0) {
                    builder.append(" | ");
                }

                builder.append(formatChunk(new ChunkPos(state.debugChunks.getLong(i))));
            }
            lines.add(builder.toString());
        }

        int focusChunkX = state.focusChunk == Long.MIN_VALUE ? 0 : new ChunkPos(state.focusChunk).x;
        int focusChunkZ = state.focusChunk == Long.MIN_VALUE ? 0 : new ChunkPos(state.focusChunk).z;
        BlockPos aimBlock = parseBlock(state.lastAimBlock);
        return new SpyglassDebugPayload(
            active,
            state.remoteViewportActive,
            state.lastNormalViewDistance,
            MAX_FOCUS_DISTANCE_CHUNKS,
            state.lastChunkCacheRadius,
            focusChunkX,
            focusChunkZ,
            SCOPED_VIEW_RADIUS_CHUNKS,
            aimBlock == null ? Integer.MIN_VALUE : aimBlock.getX(),
            aimBlock == null ? Integer.MIN_VALUE : aimBlock.getY(),
            aimBlock == null ? Integer.MIN_VALUE : aimBlock.getZ(),
            state.lastRemoteCameraPosition == null ? Double.NaN : state.lastRemoteCameraPosition.x,
            state.lastRemoteCameraPosition == null ? Double.NaN : state.lastRemoteCameraPosition.y,
            state.lastRemoteCameraPosition == null ? Double.NaN : state.lastRemoteCameraPosition.z,
            lines
        );
    }

    private static String formatChunk(ChunkPos chunkPos) {
        return chunkPos.x + "," + chunkPos.z;
    }

    private static String formatBlock(BlockPos blockPos) {
        if (blockPos == null) {
            return "none";
        }

        return blockPos.getX() + "," + blockPos.getY() + "," + blockPos.getZ();
    }

    private static BlockPos parseBlock(String blockText) {
        if (blockText == null || blockText.equals("none")) {
            return null;
        }

        String[] parts = blockText.split(",", 3);
        if (parts.length != 3) {
            return null;
        }

        try {
            return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static AimSnapshot captureAimSnapshot(ServerPlayer player, ServerLevel level, Vec3 eyePosition, Vec3 normalizedLook) {
        Vec3 end = eyePosition.add(normalizedLook.scale(MAX_FOCUS_DISTANCE_CHUNKS * 16.0));
        BlockHitResult hitResult = level.clip(new ClipContext(eyePosition, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hitResult.getType() != HitResult.Type.MISS) {
            BlockPos blockPos = hitResult.getBlockPos();
            return new AimSnapshot(blockPos, new ChunkPos(blockPos), true);
        }

        BlockPos fallbackBlock = BlockPos.containing(end);
        return new AimSnapshot(fallbackBlock, new ChunkPos(fallbackBlock), false);
    }

    private static Vec3 computeRemoteCameraPosition(ServerPlayer player, ServerLevel level, FocusSelection focusSelection) {
        Vec3 lookVector = player.getViewVector(1.0F);
        double lookLength = lookVector.length();
        if (lookLength < 1.0E-4 || focusSelection.focusChunk() == null) {
            return null;
        }

        Vec3 normalizedLook = lookVector.scale(1.0 / lookLength);
        Vec3 target = focusSelection.aimBlock() != null
            ? Vec3.atCenterOf(focusSelection.aimBlock())
            : new Vec3(
                focusSelection.focusChunk().getMiddleBlockX() + 0.5,
                player.getEyeY(),
                focusSelection.focusChunk().getMiddleBlockZ() + 0.5
            );

        for (double distance = REMOTE_CAMERA_STANDOFF_BLOCKS; distance >= 4.0; distance -= 2.0) {
            Vec3 candidate = target.subtract(normalizedLook.scale(distance));
            if (isOpenCameraPosition(level, candidate)) {
                return candidate;
            }
        }

        return target.subtract(normalizedLook.scale(4.0));
    }

    private static boolean isOpenCameraPosition(ServerLevel level, Vec3 candidate) {
        BlockPos blockPos = BlockPos.containing(candidate);
        return level.isEmptyBlock(blockPos) && level.isEmptyBlock(blockPos.above());
    }

    private static int computeScopedRenderDistance(int normalViewDistance) {
        return Math.max(normalViewDistance, REMOTE_CHUNK_CACHE_RADIUS_CHUNKS);
    }

    private static void prepareChunkForStreaming(ServerLevel level, ChunkPos chunkPos) {
        ChunkAccess chunkAccess = level.getChunkSource().getChunk(chunkPos.x, chunkPos.z, ChunkStatus.FULL, true);
        if (!(chunkAccess instanceof LevelChunk)) {
            return;
        }
    }

    private enum ProbeStatus {
        READY,
        PENDING,
        ABSENT
    }

    private record CandidateChunk(ChunkPos chunkPos, double alignment, double distanceSquared) {}

    private record WindowChunk(ChunkPos chunkPos, int chebyshevDistance, int distanceSquared) {}

    private record AimSnapshot(BlockPos blockPos, ChunkPos chunkPos, boolean hitBlock) {}

    private record FocusSelection(
        @javax.annotation.Nullable ChunkPos focusChunk,
        int rayChunkCount,
        int pendingChunks,
        int unavailableChunks,
        int focusDistanceChunks,
        @javax.annotation.Nullable BlockPos aimBlock,
        @javax.annotation.Nullable ChunkPos aimChunk
    ) {
        private static FocusSelection empty() {
            return new FocusSelection(null, 0, 0, 0, 0, null, null);
        }
    }

    private static final class PlayerStreamState {
        private final LongOpenHashSet activeChunks = new LongOpenHashSet();
        private final LongArrayList orderedActiveChunks = new LongArrayList();
        private final LongArrayList debugChunks = new LongArrayList();
        private final LongOpenHashSet sentChunks = new LongOpenHashSet();
        private net.minecraft.resources.ResourceKey<Level> dimension;
        private long focusChunk = Long.MIN_VALUE;
        private ChunkPos lastPlayerChunk = new ChunkPos(0, 0);
        private int lastNormalViewDistance;
        private int lastCandidateCount;
        private int lastPendingChunkScans;
        private int lastUnavailableChunks;
        private int lastDirectSentChunks;
        private int lastChunkCacheRadius = -1;
        private int lastFocusDistanceChunks;
        private String lastAimBlock = "none";
        private String lastAimChunk = "none";
        private boolean remoteViewportActive;
        private boolean lastRemoteViewportActive;
        private Vec3 lastRemoteCameraPosition;
        private long lastSyncedFocusChunk = Long.MIN_VALUE;
        private int centerSyncWarmupTicks;
    }
}
