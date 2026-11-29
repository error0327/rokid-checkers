package com.rokidstarter.hello;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class Checkers {
    private static final int[] DIRECTIONS = {-1, 1};
    private static final int WIN = 100_000;

    enum Level {
        EASY("Easy", "Random legal moves", 0),
        NORMAL("Normal", "Looks 3 turns ahead", 3),
        HARD("Hard", "Looks 6 turns ahead", 6);

        final String label;
        final String detail;
        final int depth;

        Level(String label, String detail, int depth) {
            this.label = label;
            this.detail = detail;
            this.depth = depth;
        }
    }

    record Move(int from, int to, int captured) {}

    static final class Position {
        final byte[] board;
        final boolean humanTurn;
        final int forcedSquare;
        final int quietTurns;

        Position(byte[] board, boolean humanTurn, int forcedSquare, int quietTurns) {
            this.board = board;
            this.humanTurn = humanTurn;
            this.forcedSquare = forcedSquare;
            this.quietTurns = quietTurns;
        }

        List<Move> legalMoves() {
            if (forcedSquare >= 0) {
                List<Move> jumps = new ArrayList<>();
                collect(forcedSquare, jumps, null);
                return jumps;
            }
            List<Move> jumps = new ArrayList<>();
            List<Move> steps = new ArrayList<>();
            for (int i = 0; i < board.length; i++) {
                if (humanTurn ? board[i] > 0 : board[i] < 0) {
                    collect(i, jumps, steps);
                }
            }
            return jumps.isEmpty() ? steps : jumps;
        }

        private void collect(int from, List<Move> jumps, List<Move> steps) {
            int piece = board[from];
            int row = from / 8;
            int col = from % 8;
            for (int dy : DIRECTIONS) {
                if (Math.abs(piece) == 1 && dy != -Integer.signum(piece)) {
                    continue;
                }
                for (int dx : DIRECTIONS) {
                    if (!inside(row + dy, col + dx)) {
                        continue;
                    }
                    int neighbor = (row + dy) * 8 + col + dx;
                    if (board[neighbor] == 0 && steps != null) {
                        steps.add(new Move(from, neighbor, -1));
                    } else if (piece * board[neighbor] < 0 && inside(row + 2 * dy, col + 2 * dx)) {
                        int landing = (row + 2 * dy) * 8 + col + 2 * dx;
                        if (board[landing] == 0) {
                            jumps.add(new Move(from, landing, neighbor));
                        }
                    }
                }
            }
        }

        Position apply(Move move) {
            byte[] next = board.clone();
            byte piece = next[move.from()];
            next[move.from()] = 0;
            boolean jump = move.captured() >= 0;
            if (jump) {
                next[move.captured()] = 0;
            }
            boolean crown = (piece == 1 && move.to() < 8) || (piece == -1 && move.to() >= 56);
            next[move.to()] = crown ? (byte) (piece * 2) : piece;
            if (jump && !crown) {
                Position continuation = new Position(next, humanTurn, move.to(), 0);
                if (!continuation.legalMoves().isEmpty()) {
                    return continuation;
                }
            }
            int quiet = jump || Math.abs(piece) == 1 ? 0 : quietTurns + 1;
            return new Position(next, !humanTurn, -1, quiet);
        }
    }

    static Position initial() {
        byte[] board = new byte[64];
        for (int i = 0; i < board.length; i++) {
            int row = i / 8;
            if (playable(i)) {
                board[i] = row < 3 ? (byte) -1 : row > 4 ? (byte) 1 : 0;
            }
        }
        return new Position(board, true, -1, 0);
    }

    static boolean playable(int square) {
        return (square / 8 + square % 8) % 2 == 1;
    }

    static String label(int square) {
        return "" + (char) ('A' + square % 8) + (8 - square / 8);
    }

    static Move choose(Position position, Level level, Random random) {
        List<Move> moves = position.legalMoves();
        if (moves.isEmpty()) {
            return null;
        }
        if (level.depth == 0) {
            return moves.get(random.nextInt(moves.size()));
        }
        Move best = moves.get(0);
        int bestScore = -2 * WIN;
        for (Move move : moves) {
            Position next = position.apply(move);
            int depth = level.depth - (next.humanTurn ? 1 : 0);
            int score = search(next, depth, bestScore, 2 * WIN);
            if (score > bestScore) {
                best = move;
                bestScore = score;
            }
        }
        return best;
    }

    private static int search(Position position, int depth, int alpha, int beta) {
        List<Move> moves = position.legalMoves();
        if (moves.isEmpty()) {
            return position.humanTurn ? WIN + depth : -WIN - depth;
        }
        if (position.quietTurns >= 80) {
            return 0;
        }
        if (depth == 0 && position.forcedSquare < 0) {
            return evaluate(position.board);
        }
        int best = position.humanTurn ? 2 * WIN : -2 * WIN;
        for (Move move : moves) {
            Position next = position.apply(move);
            int remaining = Math.max(0, depth - (next.humanTurn != position.humanTurn ? 1 : 0));
            int score = search(next, remaining, alpha, beta);
            if (position.humanTurn) {
                best = Math.min(best, score);
                beta = Math.min(beta, best);
            } else {
                best = Math.max(best, score);
                alpha = Math.max(alpha, best);
            }
            if (alpha >= beta) {
                break;
            }
        }
        return best;
    }

    private static int evaluate(byte[] board) {
        int score = 0;
        for (int i = 0; i < board.length; i++) {
            int piece = board[i];
            if (piece != 0) {
                int row = i / 8;
                int advance = piece > 0 ? 7 - row : row;
                int center = 4 - Math.abs(3 - i % 8);
                int value = (Math.abs(piece) == 2 ? 175 : 100 + 3 * advance) + 2 * center;
                score -= Integer.signum(piece) * value;
            }
        }
        return score;
    }

    private static boolean inside(int row, int col) {
        return row >= 0 && row < 8 && col >= 0 && col < 8;
    }
}
