package bons.furious.patch.datapack_selectors;

import java.util.Arrays;
import java.util.Collection;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.Scoreboard;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides; exists only for an objective a gated selector asked about): the
 * scores of one objective. SRG: m_83498_ getPlayerScores(objective), m_83461_ hasPlayerScore, m_83471_
 * getOrCreatePlayerScore, m_83400_ getScore, m_83405_ getOwner.
 *
 * The list holds at least every score the scoreboard has for the objective: it starts as the scoreboard's own collection and
 * every Score made for the objective is added by its constructor (ScoreMadeMixin). It may also hold scores that were removed
 * since; a score in range therefore counts only when the scoreboard still answers with that very object. When the list has
 * doubled it is dropped and taken from the scoreboard again (at most every RECOUNT ticks); an objective with more than MOST
 * holders is not followed at all for RETRY ticks. While there is no list the answer is "maybe": the original scan.
 */
public final class ScoreList {
    static final int MOST = 512, SMALLEST = 64, RECOUNT = 100, RETRY = 1200;
    /** Set by the first Score constructed: without the constructor hook no answer is ever given. */
    private static volatile boolean hooked;

    private Score[] scores;     // null: not followed now
    private int size, room, countedAt, wait;
    private boolean counted;
    private Score last;         // the score that was in range last time: asked first

    /** Score's constructor. */
    public static void made(Score score, Objective objective) {
        if (!hooked) hooked = true;
        if (objective != null && (Object) objective instanceof TrackedObjective tracked) {
            ScoreList list = tracked.bons$scoreList();
            if (list != null) list.add(score);
        }
    }

    private synchronized void add(Score score) {
        if (this.scores == null) return;
        if (this.size >= this.room) {
            this.scores = null;
            this.last = null;
            this.size = 0;
            return;
        }
        if (this.size == this.scores.length) this.scores = Arrays.copyOf(this.scores, Math.min(this.room, this.size * 2));
        this.scores[this.size++] = score;
    }

    /** False only when no score the scoreboard holds for the objective is in range. */
    synchronized boolean mayMatch(Scoreboard board, Objective objective, MinMaxBounds.Ints range, int now) {
        if (!hooked) return true;
        if (this.scores == null && !count(board, objective, now)) return true;
        Score hint = this.last;
        if (hint != null && range.m_55390_(hint.m_83400_()) && present(board, objective, hint)) return true;
        Score[] all = this.scores;
        for (int i = 0, n = this.size; i < n; i++) {
            Score s = all[i];
            if (range.m_55390_(s.m_83400_()) && present(board, objective, s)) {
                this.last = s;
                return true;
            }
        }
        return false;
    }

    private static boolean present(Scoreboard board, Objective objective, Score score) {
        String holder = score.m_83405_();
        return board.m_83461_(holder, objective) && board.m_83471_(holder, objective) == score;
    }

    /** Take the scoreboard's collection, unless that was done a moment ago or there are too many holders. */
    private boolean count(Scoreboard board, Objective objective, int now) {
        if (this.counted && now - this.countedAt >= 0 && now - this.countedAt < this.wait) return false;
        this.counted = true;
        this.countedAt = now;
        Collection<Score> held = board.m_83498_(objective);
        int n = held.size();
        if (n > MOST) {
            this.wait = RETRY;
            return false;
        }
        this.wait = RECOUNT;
        this.room = Math.max(SMALLEST, n * 2);
        this.scores = held.toArray(new Score[Math.max(16, n)]);
        this.size = n;
        this.last = null;
        return true;
    }
}
