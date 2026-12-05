package no.atm10.ae2tweaks;

import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the largest craftable amount with AE2's own planner. Each probe is a simulated crafting calculation;
 * its ingredient usage versus network stock predicts the next amount (exact for linear recipes), and a binary
 * search between the best verified and the smallest failed amount finishes non-linear cases.
 */
public final class MaxCraftSearch {
    public static final long MAX_AMOUNT = 1_000_000;
    public static final long TIMEOUT_MS = 30_000;
    private static final int ESTIMATE_ROUNDS = 6;
    private static final Logger LOG = LoggerFactory.getLogger("atm10_ae2tweaks");
    private static final Set<UUID> ACTIVE_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final ExecutorService WORKERS = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "ATM10 Max Craft");
        thread.setDaemon(true);
        return thread;
    });

    /** amount is always verified craftable; complete is false when the search stopped early. */
    public record Result(long amount, boolean complete) {}

    /** stockRatio: how many times over the network stock covers this plan's ingredients. */
    private record Probe(long amount, boolean craftable, double stockRatio) {}

    private final MinecraftServer server;
    private final ICraftingService crafting;
    private final IStorageService storage;
    private final ICraftingSimulationRequester requester;
    private final Level level;
    private final AEKey what;
    private final long deadline = System.currentTimeMillis() + TIMEOUT_MS;
    private long affordable;
    private int probes;

    private MaxCraftSearch(ServerPlayer player, ICraftingService crafting, IStorageService storage,
                           IActionSource source, AEKey what) {
        this.server = player.server;
        this.crafting = crafting;
        this.storage = storage;
        this.requester = () -> source;
        this.level = player.level();
        this.what = what;
    }

    /** Runs the search off-thread and delivers the result on the server thread. One search per player at a time. */
    public static void start(ServerPlayer player, ICraftingService crafting, IStorageService storage,
                             IActionSource source, AEKey what, Consumer<Result> onResult) {
        UUID playerId = player.getUUID();
        if (!ACTIVE_PLAYERS.add(playerId)) {
            return;
        }
        MaxCraftSearch search = new MaxCraftSearch(player, crafting, storage, source, what);
        WORKERS.execute(() -> {
            long started = System.currentTimeMillis();
            Result result = search.run();
            LOG.info("Max craft {} for {}: {} ({}, {} probes, {} ms)", what, player.getGameProfile().getName(),
                    result.amount(), result.complete() ? "complete" : "stopped early", search.probes,
                    System.currentTimeMillis() - started);
            search.server.execute(() -> {
                ACTIVE_PLAYERS.remove(playerId);
                onResult.accept(result);
            });
        });
    }

    private Result run() {
        try {
            return new Result(search(), true);
        } catch (TimeoutException e) {
            return new Result(affordable, false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(affordable, false);
        } catch (RuntimeException e) {
            LOG.warn("Max craft search for {} failed", what, e);
            return new Result(affordable, false);
        }
    }

    private long search() throws TimeoutException, InterruptedException {
        Probe probe = probe(1);
        if (!probe.craftable()) {
            return 0;
        }
        affordable = 1;
        long unaffordable = MAX_AMOUNT + 1;
        for (int round = 0; round < ESTIMATE_ROUNDS && unaffordable - affordable > 1; round++) {
            probe = probe(estimate(probe, unaffordable));
            if (probe.craftable()) {
                affordable = probe.amount();
            } else {
                unaffordable = probe.amount();
            }
        }
        while (unaffordable - affordable > 1) {
            long middle = (affordable + unaffordable) >>> 1;
            if (probe(middle).craftable()) {
                affordable = middle;
            } else {
                unaffordable = middle;
            }
        }
        return affordable;
    }

    /** Scales the last probe by its stock ratio, kept strictly between the known bounds. */
    private long estimate(Probe last, long unaffordable) {
        double scaled = Math.floor(last.amount() * last.stockRatio());
        long guess = scaled >= unaffordable ? unaffordable - 1 : (long) scaled;
        return Math.max(affordable + 1, Math.min(unaffordable - 1, guess));
    }

    private Probe probe(long amount) throws TimeoutException, InterruptedException {
        probes++;
        Supplier<Future<ICraftingPlan>> begin = () ->
                crafting.beginCraftingCalculation(level, requester, what, amount, CalculationStrategy.REPORT_MISSING_ITEMS);
        Future<ICraftingPlan> calculation = null;
        try {
            calculation = server.submit(begin).get(remainingMs(), TimeUnit.MILLISECONDS);
            ICraftingPlan plan = calculation.get(remainingMs(), TimeUnit.MILLISECONDS);
            Supplier<Double> ratio = () -> stockRatio(plan);
            return new Probe(amount, plan.missingItems().isEmpty(),
                    server.submit(ratio).get(remainingMs(), TimeUnit.MILLISECONDS));
        } catch (ExecutionException e) {
            return new Probe(amount, false, 0);
        } catch (TimeoutException e) {
            if (calculation != null) {
                calculation.cancel(true);
            }
            throw e;
        }
    }

    /** Runs on the server thread: min over ingredients of stock / (used + missing). */
    private double stockRatio(ICraftingPlan plan) {
        KeyCounter stock = storage.getCachedInventory();
        KeyCounter needed = new KeyCounter();
        needed.addAll(plan.usedItems());
        needed.addAll(plan.missingItems());
        double ratio = Double.POSITIVE_INFINITY;
        for (var entry : needed) {
            if (entry.getLongValue() > 0) {
                ratio = Math.min(ratio, (double) stock.get(entry.getKey()) / entry.getLongValue());
            }
        }
        return ratio;
    }

    private long remainingMs() throws TimeoutException {
        long remaining = deadline - System.currentTimeMillis();
        if (remaining <= 0) {
            throw new TimeoutException();
        }
        return remaining;
    }
}
