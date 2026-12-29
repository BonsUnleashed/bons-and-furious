package bons.furious.patch.datapack_selectors;

import java.util.Arrays;
import java.util.Collection;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

/**
 * vanilla_selector_score_gate (Minecraft 1.21.1, both sides; exists only for an objective a gated selector asked about): the
 * scores of one objective, each with its holder.
 *
 * The list holds at least every score the scoreboard has for the objective: it starts from the scoreboard's own holders and
 * every score the scoreboard makes for the objective is added as it is made (ScoreboardMadeMixin); reading scores from a save
 * drops all lists. It may also hold scores that were removed since; a score in range therefore counts only when the scoreboard
 * still answers with that very object. When the list has doubled it is dropped and taken from the scoreboard again (at most
 * every RECOUNT ticks); an objective with more than MOST holders is not followed at all for RETRY ticks. While there is no list
 * the answer is "maybe": the original scan.
 */
public final class ScoreList {
    static final int MOST = 512, SMALLEST = 64, RECOUNT = 100, RETRY = 1200;
    /** Set by the first score a scoreboard asks for: without that hook no answer is ever given. */
    private static volatile boolean hooked;

    private Score[] scores;     // null: not followed now
    private ScoreHolder[] holders;
    private int size, room, countedAt, wait;
    private boolean counted;
    private int last = -1;      // the place of the score that was in range last time: asked first

    /** Scoreboard.getOrCreatePlayerScore has its score; made: it did not exist before. */
    public static void asked(Score score, Objective objective, ScoreHolder holder, boolean made) {
        if (!hooked) hooked = true;
        if (made && objective != null && (Object) objective instanceof TrackedObjective tracked) {
            ScoreList list = tracked.bons$scoreList();
            if (list != null) list.add(score, holder.getScoreboardName());
        }
    }

    /** Scoreboard.loadPlayerScores put scores in place without asking for them: every list starts again. */
    public static void loaded(Scoreboard board) {
        for (Objective objective : board.getObjectives()) {
            if ((Object) objective instanceof TrackedObjective tracked && tracked.bons$scoreList() != null) tracked.bons$setScoreList(null);
        }
    }

    private synchronized void add(Score score, String holder) {
        if (this.scores == null) return;
        if (this.size >= this.room) {
            this.scores = null;
            this.holders = null;
            this.last = -1;
            this.size = 0;
            return;
        }
        if (this.size == this.scores.length) {
            int length = Math.min(this.room, this.size * 2);
            this.scores = Arrays.copyOf(this.scores, length);
            this.holders = Arrays.copyOf(this.holders, length);
        }
        this.holders[this.size] = ScoreHolder.forNameOnly(holder);
        this.scores[this.size++] = score;
    }

    /** False only when no score the scoreboard holds for the objective is in range. */
    synchronized boolean mayMatch(Scoreboard board, Objective objective, MinMaxBounds.Ints range, int now) {
        if (!hooked) return true;
        if (this.scores == null && !count(board, objective, now)) return true;
        if (this.last >= 0 && inRange(board, objective, range, this.last)) return true;
        for (int i = 0, n = this.size; i < n; i++) {
            if (inRange(board, objective, range, i)) {
                this.last = i;
                return true;
            }
        }
        return false;
    }

    private boolean inRange(Scoreboard board, Objective objective, MinMaxBounds.Ints range, int i) {
        Score score = this.scores[i];
        return range.matches(score.value()) && board.getPlayerScoreInfo(this.holders[i], objective) == score;
    }

    /** Take the scoreboard's holders, unless that was done a moment ago, there are too many, or a score is not vanilla's own object. */
    private boolean count(Scoreboard board, Objective objective, int now) {
        if (this.counted && now - this.countedAt >= 0 && now - this.countedAt < this.wait) return false;
        this.counted = true;
        this.countedAt = now;
        this.wait = RETRY;
        Collection<PlayerScoreEntry> held = board.listPlayerScores(objective);
        int n = held.size();
        if (n > MOST) return false;
        Score[] scores = new Score[Math.max(16, n)];
        ScoreHolder[] holders = new ScoreHolder[scores.length];
        int i = 0;
        for (PlayerScoreEntry entry : held) {
            ScoreHolder holder = ScoreHolder.forNameOnly(entry.owner());
            if (!(board.getPlayerScoreInfo(holder, objective) instanceof Score score)) return false;
            holders[i] = holder;
            scores[i++] = score;
        }
        this.wait = RECOUNT;
        this.room = Math.max(SMALLEST, n * 2);
        this.scores = scores;
        this.holders = holders;
        this.size = n;
        this.last = -1;
        return true;
    }
}
