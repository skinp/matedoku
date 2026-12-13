import com.matedoku.app.Puzzle;
import java.util.Arrays;

/** Prints daily-ramp test vectors + a performance sweep.
 *  Run from the repo root after compiling src to build/test-classes:
 *  javac -d build/test-classes src/com/matedoku/app/Puzzle.java
 *  java -cp build/test-classes tools/DailyVectors.java */
public class DailyVectors {
    static String regionHash(Puzzle p) {
        long h = 0xcbf29ce484222325L;
        for (int r = 0; r < p.n; r++)
            for (int c = 0; c < p.n; c++) {
                h ^= p.region[r][c] + 1;
                h *= 0x100000001b3L;
            }
        return String.format("%016x", h);
    }

    public static void main(String[] args) {
        String[] dow = {"", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        System.out.println("== vectors: legacy week + first ramp week ==");
        for (int d = 20261211; d <= 20261220; d++) {
            long t0 = System.nanoTime();
            Puzzle.DailyBoard b = Puzzle.forDailyDetailed(d,
                    Puzzle.dailyAlgoForDate(d));
            long ms = (System.nanoTime() - t0) / 1_000_000;
            System.out.printf("%d %s algo=%d grade=%s attempts=%d "
                    + "solution=%s regionFnv=%s ms=%d%n",
                    d, dow[b.weekday], b.algo, Puzzle.gradeName(b.grade),
                    b.attempts, Arrays.toString(b.puzzle.solutionCol),
                    regionHash(b.puzzle), ms);
        }
        System.out.println("== sweep: 52 weeks from 2026-12-14 ==");
        int[] maxAttempts = new int[8];
        long[] maxMs = new long[8];
        long[] totalMs = new long[8];
        int[] count = new int[8];
        int[] gradeCount = new int[6];
        int date = 20261214;
        for (int i = 0; i < 364; i++) {
            long t0 = System.nanoTime();
            Puzzle.DailyBoard b = Puzzle.forDailyDetailed(date,
                    Puzzle.DAILY_ALGO_RAMP);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            maxAttempts[b.weekday] = Math.max(maxAttempts[b.weekday],
                    b.attempts);
            maxMs[b.weekday] = Math.max(maxMs[b.weekday], ms);
            totalMs[b.weekday] += ms;
            count[b.weekday]++;
            gradeCount[b.grade]++;
            if (!Puzzle.dailyCapOk(b.weekday, b.grade))
                System.out.println("CAP VIOLATION " + date);
            date = nextDate(date);
        }
        for (int w = 1; w <= 7; w++)
            System.out.printf("%s n=%d maxAttempts=%d avgMs=%d maxMs=%d%n",
                    dow[w], count[w], maxAttempts[w],
                    totalMs[w] / Math.max(1, count[w]), maxMs[w]);
        System.out.println("grades Easy..Master: "
                + Arrays.toString(Arrays.copyOfRange(gradeCount, 1, 6)));
    }

    static int nextDate(int dateInt) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(dateInt / 10000, dateInt / 100 % 100 - 1, dateInt % 100);
        c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        return c.get(java.util.Calendar.YEAR) * 10000
                + (c.get(java.util.Calendar.MONTH) + 1) * 100
                + c.get(java.util.Calendar.DAY_OF_MONTH);
    }
}
