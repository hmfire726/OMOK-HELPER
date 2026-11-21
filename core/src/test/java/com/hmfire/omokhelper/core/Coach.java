package com.hmfire.omokhelper.core;

// 복기 도구 (테스트가 아니라 main 으로 실행): 대국 로그(GAME/MOVES 줄)를 읽어 진 판의 패착과 대안을 찾는다.

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 진 판 복기: 내 수마다 "이 수 뒤에 상대에게 필승 수순(VCF/VCT)이 생겼는가"를 깊게 확인해서
 * 처음으로 지게 된 수(패착)를 찾고, 그 자리에서 지지 않는 수가 있었는지 확인한다.
 */
public class Coach {
    static final Pattern GAME = Pattern.compile("GAME (\\w+) (\\d+) g(\\d+) (\\S+) mine=([BW]) winner=(\\w+) moves=(\\d+) end=(.*)");

    static final class Game {
        Rule rule; long ms; int g; String name; int mine; String winner; String end; List<Integer> moves = new ArrayList<>();
    }

    /** 26주형 시작 3수 + 기록된 수 */
    static List<Integer> fullLine(Game gm) {
        List<Integer> l = new ArrayList<>();
        int center = 7 * 15 + 7;
        int opening = gm.g % 13;
        boolean direct = (gm.g / 13) % 2 == 0;
        l.add(center);
        l.add(direct ? center - 15 : center - 15 + 1);
        int[] d3 = direct ? Openings.DIRECT_POS[opening] : Openings.INDIRECT_POS[opening];
        l.add((7 - d3[1]) * 15 + 7 + d3[0]);
        l.addAll(gm.moves);
        return l;
    }

    static Position at(Game gm, List<Integer> line, int plies) {
        Position p = new Position(15, gm.rule);
        for (int i = 0; i < plies; i++) p.play(line.get(i));
        return p;
    }

    /** 상대(toMove) 필승 수순. timedOut[0]에 시간 초과 여부 */
    static int[] forcedWin(Position p, long vcfMs, long vctMs, int vctDepth, boolean[] timedOut) {
        Engine e = new Engine(new Position(15, p.rule, p.snapshot(), p.toMove()));
        int[] l = e.findVcfWithin(p.toMove(), 40, vcfMs);
        boolean to = e.timedOut();
        if (l == null) {
            l = e.findVctWithin(p.toMove(), vctDepth, vctMs);
            to = to || e.timedOut();
        }
        if (timedOut != null) timedOut[0] = l == null && to;
        return l;
    }

    public static void main(String[] args) throws Exception {
        List<Game> games = new ArrayList<>();
        for (String f : args) {
            try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                Game cur = null;
                for (String line; (line = r.readLine()) != null; ) {
                    Matcher m = GAME.matcher(line.trim());
                    if (m.matches()) {
                        cur = new Game();
                        cur.rule = Rule.valueOf(m.group(1)); cur.ms = Long.parseLong(m.group(2)); cur.g = Integer.parseInt(m.group(3));
                        cur.name = m.group(4); cur.mine = m.group(5).equals("B") ? 1 : 2; cur.winner = m.group(6); cur.end = m.group(8);
                    } else if (cur != null && line.startsWith("MOVES g" + cur.g + ":")) {
                        String rest = line.substring(line.indexOf(':') + 1).trim();
                        if (!rest.isEmpty()) for (String t : rest.split("\\s+")) cur.moves.add(Coords.parse(t, 15));
                        if (!cur.winner.equals("MINE")) games.add(cur);
                        cur = null;
                    }
                }
            }
        }
        for (Game gm : games) analyze(gm);
    }

    static void analyze(Game gm) {
        List<Integer> line = fullLine(gm);
        String tag = gm.rule + " " + gm.ms + "ms g" + gm.g + " " + gm.name + " 나=" + (gm.mine == 1 ? "흑" : "백");
        System.out.println("=== " + tag + " (" + gm.winner + ", " + gm.end + ", " + line.size() + "수)");
        int blunderPly = -1;
        int[] oppLine = null;
        int inconclusive = 0;
        for (int ply = 3; ply < line.size(); ply++) {
            Position before = at(gm, line, ply);
            if (before.toMove() != gm.mine) continue;
            Position after = at(gm, line, ply + 1);
            boolean[] to = new boolean[1];
            int[] win = forcedWin(after, 1500, 4000, 12, to);
            if (to[0]) inconclusive++;
            if (win != null) {
                blunderPly = ply;
                oppLine = win;
                break;
            }
        }
        if (blunderPly < 0) {
            System.out.println("  패착 못 찾음: 상대 필승 수순이 VCF/VCT로는 보이지 않음 (시간 초과 " + inconclusive + "회) → 전략/형세 문제");
            System.out.println("RESULT " + tag + " class=STRATEGIC");
            return;
        }
        int moveNo = blunderPly + 1;
        int played = line.get(blunderPly);
        Position before = at(gm, line, blunderPly);
        System.out.println("  첫 위험 수: " + moveNo + "수째 내 " + Coords.name(played, 15) + " → 상대 필승 수순 " + Coords.line(oppLine, 15, 14));

        // 그 자리에서 지지 않는 수가 있었나? 깊게 생각한 내 엔진의 후보 + 상대 수순에 닿는 자리 전부 확인
        Engine deep = new Engine(new Position(15, gm.rule, before.snapshot(), before.toMove()));
        Analysis da = deep.analyze(8000, 8);
        List<Integer> cands = new ArrayList<>();
        for (Analysis.Suggestion s : da.moves) cands.add(s.cell);
        for (int c = 0; c < 225; c++) {
            if (before.get(c) != 0 || before.near[c] == 0 || !before.isLegal(before.toMove(), c)) continue;
            if (!cands.contains(c)) cands.add(c);
        }
        int safe = -1, checked = 0, safeTimeouts = 0;
        List<String> safeList = new ArrayList<>();
        long budgetEnd = System.currentTimeMillis() + 120_000;
        for (int c : cands) {
            if (c == played) continue;
            if (System.currentTimeMillis() > budgetEnd) break;
            Position alt = new Position(15, gm.rule, before.snapshot(), before.toMove());
            alt.play(c);
            boolean[] to = new boolean[1];
            int[] w = forcedWin(alt, 1500, 5000, 13, to);
            checked++;
            if (w == null && !to[0]) {
                safeList.add(Coords.name(c, 15));
                if (safe < 0) safe = c;
                if (safeList.size() >= 3) break;
            } else if (w == null) {
                safeTimeouts++;
            }
        }
        // 같은 국면에서 지금 엔진은 실전 시간에 무엇을 두는가 (3번)
        StringBuilder now = new StringBuilder();
        int repeatsBad = 0;
        for (int t = 0; t < 3; t++) {
            Analysis a = new Engine(new Position(15, gm.rule, before.snapshot(), before.toMove())).analyze(gm.ms, 3);
            int b = a.best() == null ? -1 : a.best().cell;
            now.append(b < 0 ? "-" : Coords.name(b, 15)).append(a.best() != null && a.best().losing ? "(불리)" : "").append(' ');
            if (b == played || (b >= 0 && !safeList.contains(Coords.name(b, 15)))) repeatsBad++;
        }
        String cls;
        if (safe < 0) cls = safeTimeouts > 0 ? "UNCLEAR" : "ALREADY_LOST";
        else cls = oppLine.length <= 1 ? "MISSED_IMMEDIATE" : "MISSED_THREAT";
        System.out.println("  깊이 8초 분석: " + da.headline + " / 1순위 " + (da.best() == null ? "-" : Coords.name(da.best().cell, 15) + " " + da.best().reason));
        System.out.println("  지지 않는 수: " + (safeList.isEmpty() ? "없음" : String.join(", ", safeList)) + " (확인 " + checked + "수, 시간초과 " + safeTimeouts + ")");
        System.out.println("  같은 자리에서 지금 엔진(실전 시간): " + now + "→ 다시 틀림 " + repeatsBad + "/3");
        StringBuilder pre = new StringBuilder();
        for (int i = 0; i < blunderPly; i++) pre.append(i == 0 ? "" : " ").append(Coords.name(line.get(i), 15));
        System.out.println("RESULT " + tag + " class=" + cls + " ply=" + moveNo + " played=" + Coords.name(played, 15)
                + " safe=" + (safe < 0 ? "-" : Coords.name(safe, 15)) + " oppLineLen=" + oppLine.length);
        if (safe >= 0) System.out.println("BOOK " + gm.rule + " " + Coords.name(safe, 15) + " | " + pre);
    }
}
