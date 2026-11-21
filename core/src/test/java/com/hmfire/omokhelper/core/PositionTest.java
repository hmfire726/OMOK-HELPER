package com.hmfire.omokhelper.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

public class PositionTest {
    /** 증분으로 관리하는 "뜨거운 칸" 목록이 처음부터 다시 센 것과 항상 같아야 한다 */
    @Test
    public void hotListsMatchFullRecount() {
        Random rnd = new Random(3);
        for (Rule rule : Rule.values()) {
            Position p = new Position(15, rule);
            int depth = 0;
            for (int step = 0; step < 6000; step++) {
                boolean undo = depth > 0 && (depth > 60 || rnd.nextInt(3) == 0);
                if (undo) {
                    p.undo();
                    depth--;
                } else {
                    int c;
                    do c = 3 + rnd.nextInt(9) + (3 + rnd.nextInt(9)) * 15; while (p.get(c) != 0);
                    p.play(c);
                    depth++;
                }
                for (int ci = 0; ci < 2; ci++) {
                    Set<Integer> expected = new HashSet<>();
                    for (int c = 0; c < p.area; c++) {
                        if (p.get(c) != 0) continue;
                        for (int d = 0; d < 4; d++) if (p.shape(ci + 1, d, c) >= Shape.THREE) expected.add(c);
                    }
                    Set<Integer> actual = new HashSet<>();
                    for (int i = 0; i < p.hotCount[ci]; i++) assertTrue("중복", actual.add(p.hotList[ci][i]));
                    assertEquals(rule + " step " + step, expected, actual);
                }
            }
        }
    }
}
