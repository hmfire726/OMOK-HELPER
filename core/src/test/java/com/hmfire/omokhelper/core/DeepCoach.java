package com.hmfire.omokhelper.core;

// 복기 도구 (테스트가 아니라 main 으로 실행): 대국 로그(GAME/MOVES 줄)를 읽어 진 판의 패착과 대안을 찾는다.

import java.util.ArrayList;
import java.util.List;

/**
 * "이미 진 판" 복기: 처음 위험해진 수(firstPly)보다 앞의 내 수들을 거꾸로 살펴서,
 * 실제로 둔 수 뒤에는 상대가 이기지만(상대 쪽 10초 분석이 필승) 다른 수 뒤에는 그렇지 않은 자리를 찾는다.
 * 인자: RULE g mine(B|W) firstPly 수순...
 */
public class DeepCoach {
    static boolean oppWinsAfter(Rule rule, Position before, int move, long ms) {
        Position p = new Position(15, rule, before.snapshot(), before.toMove());
        p.play(move);
        if (Coach.forcedWin(p, 1500, 4000, 12, null) != null) return true;
        Analysis a = new Engine(new Position(15, rule, p.snapshot(), p.toMove())).analyze(ms, 1);
        return a.best() != null && a.best().winning;
    }

    public static void main(String[] a) throws Exception {
        // 인자: 대국 로그 파일, 처음 위험해진 수 번호
        java.util.List<String> lines = java.nio.file.Files.readAllLines(java.nio.file.Paths.get(a[0]));
        Coach.Game gm = new Coach.Game();
        for (String l : lines) {
            java.util.regex.Matcher m = Coach.GAME.matcher(l.trim());
            if (m.matches()) {
                gm.rule = Rule.valueOf(m.group(1)); gm.ms = Long.parseLong(m.group(2)); gm.g = Integer.parseInt(m.group(3));
                gm.name = m.group(4); gm.mine = m.group(5).equals("B") ? 1 : 2;
            } else if (l.startsWith("MOVES g")) {
                String rest = l.substring(l.indexOf(':') + 1).trim();
                if (!rest.isEmpty()) for (String t : rest.split("\\s+")) gm.moves.add(Coords.parse(t, 15));
            }
        }
        Rule rule = gm.rule;
        String g = String.valueOf(gm.g);
        int mine = gm.mine;
        int firstPly = Integer.parseInt(a[1]) - 1;
        List<Integer> line = Coach.fullLine(gm);
        int steps = 0;
        for (int j = firstPly - 2; j >= 3 && steps < 4; j -= 2, steps++) {
            Position before = new Position(15, rule);
            for (int i = 0; i < j; i++) before.play(line.get(i));
            if (before.toMove() != mine) { j++; continue; }
            int played = line.get(j);
            boolean playedLoses = oppWinsAfter(rule, before, played, 10_000);
            System.out.println(rule + " g" + g + " " + (j + 1) + "수째 실제 " + Coords.name(played, 15) + ": " + (playedLoses ? "상대 필승" : "상대 필승 못 찾음"));
            if (!playedLoses) {
                System.out.println("DEEP " + rule + " g" + g + " result=NOT_FOUND_BEFORE ply=" + (j + 1));
                return;
            }
            Analysis mineDeep = new Engine(new Position(15, rule, before.snapshot(), before.toMove())).analyze(10_000, 6);
            for (Analysis.Suggestion s : mineDeep.moves) {
                if (s.cell == played) continue;
                boolean loses = oppWinsAfter(rule, before, s.cell, 10_000);
                System.out.println("   대안 " + Coords.name(s.cell, 15) + " (" + s.reason + "): " + (loses ? "상대 필승" : "버팀"));
                if (!loses) {
                    StringBuilder pre = new StringBuilder();
                    for (int i = 0; i < j; i++) pre.append(i == 0 ? "" : " ").append(Coords.name(line.get(i), 15));
                    System.out.println("DEEP " + rule + " g" + g + " result=FOUND ply=" + (j + 1) + " played=" + Coords.name(played, 15) + " better=" + Coords.name(s.cell, 15));
                    System.out.println("BOOK " + rule + " " + Coords.name(s.cell, 15) + " | " + pre);
                    return;
                }
            }
        }
        System.out.println("DEEP " + rule + " g" + g + " result=LOST_EARLY (앞의 " + steps + "수 모두 상대 필승)");
    }
}
