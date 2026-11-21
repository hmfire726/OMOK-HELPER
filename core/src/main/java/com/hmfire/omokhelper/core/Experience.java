package com.hmfire.omokhelper.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * 경험 수: 지난 대국에서 배운 국면 → 둘 수. 판을 돌리거나 뒤집은 같은 국면에서도 찾는다.
 * <ul>
 *   <li>{@link ExperienceData}: 복기로 확인한 "패착 대신 둘 수" (우선)</li>
 *   <li>experience.txt (리소스): 이긴 대국에서 둔 수 기억</li>
 * </ul>
 */
public final class Experience {
    private Experience() {}

    private static final int N = 15;
    private static final long[][] Z = new long[2][N * N];
    private static final long WHITE_TO_MOVE;
    static {
        Random r = new Random(0x0E0E_5EEDL);
        for (int c = 0; c < 2; c++)
            for (int i = 0; i < N * N; i++) Z[c][i] = r.nextLong();
        WHITE_TO_MOVE = r.nextLong();
    }

    private static Map<Long, Integer> freestyle, renju;

    private static synchronized void ensureLoaded() {
        if (freestyle != null) return;
        Map<Long, Integer> f = new HashMap<>(), rj = new HashMap<>();
        // 이긴 대국 기억을 먼저 넣고, 복기로 확인한 수정이 같은 국면을 덮어쓴다
        for (String line : readResource("experience.txt")) add(line, f, rj);
        for (String line : ExperienceData.LINES) add(line, f, rj);
        freestyle = f;
        renju = rj;
    }

    private static java.util.List<String> readResource(String name) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try (java.io.InputStream in = Experience.class.getResourceAsStream(name)) {
            if (in == null) return out;
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            for (String line; (line = r.readLine()) != null; ) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) out.add(line);
            }
        } catch (java.io.IOException ignored) {
            // 기억 파일을 못 읽으면 기억 없이 동작
        }
        return out;
    }

    /**
     * 두 가지 줄 형식:
     * <pre>
     *   RULE 둘수 | 수순          — 그 국면(수순 뒤)에서는 "둘수"
     *   G RULE B|W 까지 | 수순    — 대국 기억: B(흑)/W(백) 쪽의 수 중 앞에서부터 "까지"번째 수 전까지를 모두 기억
     * </pre>
     */
    private static void add(String line, Map<Long, Integer> f, Map<Long, Integer> rj) {
        try {
            String[] parts = line.split("\\|");
            String[] head = parts[0].trim().split("\\s+");
            String[] seqText = parts[1].trim().split("\\s+");
            int[] seq = new int[seqText.length];
            for (int i = 0; i < seq.length; i++) seq[i] = Coords.parse(seqText[i], N);
            int[] board = new int[N * N];
            if (head[0].equals("G")) {
                Map<Long, Integer> m = Rule.valueOf(head[1]) == Rule.RENJU ? rj : f;
                int mine = head[2].equals("B") ? Position.BLACK : Position.WHITE;
                int upto = Math.min(Integer.parseInt(head[3]), seq.length);
                int color = Position.BLACK;
                for (int i = 0; i < upto; i++) {
                    if (color == mine && i >= 3) {
                        long[] key = canonical(board, color);
                        m.put(key[0], map((int) key[1], seq[i]));
                    }
                    board[seq[i]] = color;
                    color = 3 - color;
                }
            } else {
                Map<Long, Integer> m = Rule.valueOf(head[0]) == Rule.RENJU ? rj : f;
                int move = Coords.parse(head[1], N);
                int color = Position.BLACK;
                for (int c : seq) {
                    board[c] = color;
                    color = 3 - color;
                }
                long[] key = canonical(board, color);
                m.put(key[0], map((int) key[1], move));
            }
        } catch (RuntimeException ignored) {
            // 잘못된 줄은 건너뛴다
        }
    }

    /** 실행 중에 새로 배운 국면을 더한다 (수순 = 그 국면까지, 흑부터) */
    static synchronized void remember(Rule rule, int[] sequence, int move) {
        ensureLoaded();
        int[] board = new int[N * N];
        int color = Position.BLACK;
        for (int c : sequence) {
            board[c] = color;
            color = 3 - color;
        }
        long[] key = canonical(board, color);
        (rule == Rule.RENJU ? renju : freestyle).put(key[0], map((int) key[1], move));
    }

    /** 이 국면에서 배운 수 (칸 번호), 없으면 -1 */
    public static int lookup(Position p) {
        if (p.size != N) return -1;
        ensureLoaded();
        Map<Long, Integer> m = p.rule == Rule.RENJU ? renju : freestyle;
        if (m.isEmpty()) return -1;
        long[] key = canonical(p.board, p.toMove());
        Integer canon = m.get(key[0]);
        if (canon == null) return -1;
        int move = map(inverse((int) key[1]), canon);
        return p.isLegal(p.toMove(), move) ? move : -1;
    }

    /** 배운 국면 수 */
    public static int size() {
        ensureLoaded();
        return freestyle.size() + renju.size();
    }

    /** 8가지 대칭 중 해시가 가장 작은 쪽 → {해시(차례 포함), 대칭 번호} */
    static long[] canonical(int[] board, int toMove) {
        long best = 0;
        int bestT = -1;
        for (int t = 0; t < 8; t++) {
            long h = 0;
            for (int c = 0; c < board.length; c++) {
                if (board[c] != Position.EMPTY) h ^= Z[board[c] - 1][map(t, c)];
            }
            if (bestT < 0 || h < best) {
                best = h;
                bestT = t;
            }
        }
        if (toMove == Position.WHITE) best ^= WHITE_TO_MOVE;
        return new long[]{best, bestT};
    }

    /** 대칭 t로 칸 옮기기 (가운데 기준 회전·뒤집기) */
    static int map(int t, int cell) {
        int m = N / 2;
        int[] xy = Openings.transform(t, cell % N - m, cell / N - m);
        return (xy[1] + m) * N + (xy[0] + m);
    }

    /** 회전은 반대 방향으로, 뒤집기를 포함한 것은 자기 자신이 역 */
    static int inverse(int t) {
        return t < 4 ? (4 - t) % 4 : t;
    }
}
