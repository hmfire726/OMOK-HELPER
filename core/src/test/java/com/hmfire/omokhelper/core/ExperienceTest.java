package com.hmfire.omokhelper.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExperienceTest {
    private static Position replay(Rule rule, String seq) {
        Position p = new Position(15, rule);
        for (String t : seq.trim().split("\\s+")) p.play(Coords.parse(t, 15));
        return p;
    }

    /** 읽는 규칙을 그대로 흉내 내서, 국면마다 마지막 줄이 정한 수를 모은다 (두 줄 형식 모두) */
    private static java.util.Map<String, int[]> expected() {
        java.util.Map<String, int[]> last = new java.util.LinkedHashMap<>();
        for (String line : ExperienceData.LINES) {
            String[] parts = line.split("\\|");
            String[] head = parts[0].trim().split("\\s+");
            String[] seq = parts[1].trim().split("\\s+");
            boolean game = head[0].equals("G");
            Rule rule = Rule.valueOf(game ? head[1] : head[0]);
            Position p = new Position(15, rule);
            int upto = game ? Math.min(Integer.parseInt(head[3]), seq.length) : seq.length;
            int mine = game && head[2].equals("B") ? Position.BLACK : Position.WHITE;
            for (int i = 0; i < upto; i++) {
                int c = Coords.parse(seq[i], 15);
                if (game && i >= 3 && p.toMove() == mine) put(last, rule, p, c);
                p.play(c);
            }
            if (!game) put(last, rule, p, Coords.parse(head[1], 15));
        }
        return last;
    }

    private static void put(java.util.Map<String, int[]> m, Rule rule, Position p, int move) {
        long[] key = Experience.canonical(p.snapshot(), p.toMove());
        int[] board = p.snapshot();
        int[] entry = new int[board.length + 3];
        System.arraycopy(board, 0, entry, 0, board.length);
        entry[board.length] = p.toMove();
        entry[board.length + 1] = rule.ordinal();
        entry[board.length + 2] = move;
        m.put(rule + ":" + key[0], entry);
    }

    @Test
    public void everyLearnedPositionIsFoundWithItsMove() {
        assertTrue(Experience.size() > 0);
        for (int[] e : expected().values()) {
            int n = e.length - 3;
            Rule rule = Rule.values()[e[n + 1]];
            Position p = new Position(15, rule, java.util.Arrays.copyOf(e, n), e[n]);
            assertEquals(e[n + 2], Experience.lookup(p));
        }
    }

    @Test
    public void foundUnderEveryRotationAndMirror() {
        int checked = 0;
        for (int[] e : expected().values()) {
            if (checked++ > 40) break;
            int n = e.length - 3;
            Rule rule = Rule.values()[e[n + 1]];
            for (int t = 0; t < 8; t++) {
                int[] b = new int[n];
                for (int c = 0; c < n; c++) if (e[c] != 0) b[Experience.map(t, c)] = e[c];
                assertEquals("t=" + t, Experience.map(t, e[n + 2]), Experience.lookup(new Position(15, rule, b, e[n])));
            }
        }
    }

    @Test
    public void unknownPositionsAreNotFound() {
        // 판 구석의 엉뚱한 국면은 배운 적이 없다
        assertEquals(-1, Experience.lookup(replay(Rule.FREESTYLE, "A1 O15 A15 O1")));
        assertEquals(-1, Experience.lookup(replay(Rule.RENJU, "A1 O15 A15 O1")));
    }

    @Test
    public void gameMemoryIsLoaded() {
        // 이긴 대국 기억(리소스)이 실려야 수정 목록보다 훨씬 많은 국면을 안다
        assertTrue("size " + Experience.size(), Experience.size() > ExperienceData.LINES.length * 5);
    }

    @Test
    public void engineUsesLearnedMove() {
        String line = ExperienceData.LINES[0];
        for (String l : ExperienceData.LINES) if (!l.startsWith("G ")) { line = l; break; }
        String[] parts = line.split("\\|");
        String[] head = parts[0].trim().split("\\s+");
        Rule rule = Rule.valueOf(head[0]);
        Position p = replay(rule, parts[1]);
        Analysis a = new Engine(p).analyze(500, 3);
        assertEquals(Coords.parse(head[1], 15), a.best().cell);
        assertTrue(a.best().reason, a.best().reason.contains("경험"));
    }
}
