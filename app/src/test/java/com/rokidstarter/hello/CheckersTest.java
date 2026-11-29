package com.rokidstarter.hello;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Random;
import org.junit.Test;

public class CheckersTest {
    @Test public void openingMovesAreDiagonalAndComputerCanReplyAtEveryLevel() {
        var start = Checkers.initial();
        assertEquals(7, start.legalMoves().size());
        var first = find(start, "C3", "D4");
        assertNotNull(first);
        assertNull(find(start, "A3", "A5"));
        var reply = start.apply(first);
        for (var level : Checkers.Level.values()) {
            var move = Checkers.choose(reply, level, new Random(1));
            assertTrue(reply.legalMoves().contains(move));
            assertTrue(reply.apply(move).humanTurn);
        }
    }

    @Test public void capturesAreMandatoryAndStayWithTheSamePieceUntilFinished() {
        byte[] board = new byte[64];
        board[sq("C3")] = 1;
        board[sq("G3")] = 1;
        board[sq("D4")] = -1;
        board[sq("F6")] = -1;
        var position = new Checkers.Position(board, true, -1, 0);
        assertEquals(1, position.legalMoves().size());
        var first = position.apply(find(position, "C3", "E5"));
        assertTrue(first.humanTurn);
        assertEquals(sq("E5"), first.forcedSquare);
        assertEquals(0, first.board[sq("D4")]);
        var second = first.apply(find(first, "E5", "G7"));
        assertFalse(second.humanTurn);
        assertEquals(0, second.board[sq("F6")]);
        assertTrue(second.legalMoves().isEmpty());
    }

    @Test public void crowningEndsJumpAndKingCanMoveBackwardNextTurn() {
        byte[] board = new byte[64];
        board[sq("B6")] = 1;
        board[sq("C7")] = -1;
        board[sq("E7")] = -1;
        var position = new Checkers.Position(board, true, -1, 0);
        var crowned = position.apply(find(position, "B6", "D8"));
        assertFalse(crowned.humanTurn);
        assertEquals(2, crowned.board[sq("D8")]);
        assertEquals(-1, crowned.board[sq("E7")]);
        var kingTurn = new Checkers.Position(crowned.board, true, -1, 0);
        assertNotNull(find(kingTurn, "D8", "F6"));
    }

    @Test public void parsesSpokenCoordinatesAndRejectsAmbiguity() {
        assertEquals(List.of(sq("C3"), sq("D4")), MoveSpeech.parse("Move see three to D four."));
        assertEquals(List.of(sq("B2"), sq("D4"), sq("F6")),
                MoveSpeech.parse("move bravo two to delta four to foxtrot six"));
        assertEquals(List.of(sq("C3"), sq("D4")), MoveSpeech.parse("C3 to D4"));
        assertTrue(MoveSpeech.parse("move C3 to I9").isEmpty());
        assertTrue(MoveSpeech.parse("please talk to me").isEmpty());
    }

    @Test public void acceptsLetterFirstAndNumberFirstIndependently() {
        var squares = List.of(sq("E3"), sq("B6"));
        assertEquals(squares, MoveSpeech.parse("E3 to B6"));
        assertEquals(squares, MoveSpeech.parse("3E to 6B"));
        assertEquals(squares, MoveSpeech.parse("move three E to B six"));
        assertEquals(squares, MoveSpeech.parse("move echo three to six bravo"));
        assertEquals(List.of(sq("B2"), sq("C3")), MoveSpeech.parse("B2 3 C"));
        assertTrue(MoveSpeech.parse("move three E to B nine").isEmpty());
    }

    @Test public void awaitsSecondSquareAcrossSpeechPauses() {
        var command = new MoveSpeech.Command();
        assertTrue(command.accept(List.of("move three to", "move three C to")).isEmpty());
        assertEquals(sq("C3"), command.source());
        assertTrue(command.accept(List.of("", "move")).isEmpty());
        assertEquals(List.of(sq("C3"), sq("D4")), command.accept(List.of("to four D")));
    }

    @Test public void canRestartOrReplaceAnIncompleteVoiceMove() {
        var command = new MoveSpeech.Command();
        assertTrue(command.accept(List.of("C3")).isEmpty());
        assertTrue(command.accept(List.of("move E3")).isEmpty());
        assertEquals(sq("E3"), command.source());
        assertEquals(List.of(sq("C3"), sq("D4")), command.accept(List.of("move c three to d four")));
    }

    @Test public void groupsDirectionalEventsFromOneSwipe() {
        var swipes = new SwipeGate();
        assertTrue(swipes.accept(1, 100));
        assertFalse(swipes.accept(1, 160));
        assertFalse(swipes.accept(1, 350));
        assertTrue(swipes.accept(1, 610));
        assertTrue(swipes.accept(-1, 640));
    }

    @Test public void undoTracksHumanTurnsAndUsesOnlyThreeChances() {
        EasyUndo undo = new EasyUndo(3);
        var initial = Checkers.initial();
        var computerTurn = initial.apply(find(initial, "C3", "D4"));
        assertNull(undo.takeBack());
        undo.remember(initial);
        undo.remember(computerTurn);
        undo.remember(new Checkers.Position(initial.board, true, sq("C3"), 0));
        assertSame(initial, undo.takeBack());
        assertEquals(2, undo.remaining());
        assertFalse(undo.available());

        var nextTurn = new Checkers.Position(computerTurn.board, true, -1, 0);
        undo.remember(initial);
        undo.remember(nextTurn);
        assertSame(nextTurn, undo.takeBack());
        assertSame(initial, undo.takeBack());
        assertEquals(0, undo.remaining());
        undo.remember(initial);
        assertNull(undo.takeBack());
    }

    private static int sq(String label) {
        return (8 - (label.charAt(1) - '0')) * 8 + label.charAt(0) - 'A';
    }

    private static Checkers.Move find(Checkers.Position position, String from, String to) {
        return position.legalMoves().stream()
                .filter(move -> move.from() == sq(from) && move.to() == sq(to))
                .findFirst().orElse(null);
    }
}
