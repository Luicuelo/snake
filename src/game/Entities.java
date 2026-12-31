package game;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import game.Sound.Instrument;
import game.Sound.Note;
import game.Sound.Tune;

/**
 * The things of this game, to be replaced when building another one: {@link Head}, {@link Body},
 * {@link Apple} and {@link GameOver}. Each one says how it looks, moves and sounds; what they have in common is in {@link Entity}.
 *
 * <p>It is also the factory that makes them: the rules ask it for what they need, and it gives
 * them the world where they live, the sound and their sprites. It also keeps them in layers to paint them: see
 * {@link Layer}. Who is in the game, and what happens between them, is in the {@link Simulation}.
 */
final class Entities {
    /** World cells of one cell of the snake board: the width of the sprites. */
    static final int CELLS_PER_STEP = 13;
    /** Row of the first centres of the board: the scoreboard is above it. */
    static final int TOP_ROW = 2 * CELLS_PER_STEP;
    /** Cells of a bitmap per cell of a drawing: one leaves everything as it is drawn, two doubles it. */
    private static final int SCALE = 1;
    /** Cells the head advances in one move: one world cell, so it crawls instead of jumping. */
    private static final int CELLS_PER_MOVE = 1;
    /** Ticks between one move and the next: one, so it moves on every tick. */
    private static final int TICKS_PER_MOVE = 1;
    /**
     * Ticks each frame of the legs is seen: the three frames of a stride fill the time the head
     * takes to cross one cell of the snake board as closely as whole ticks allow, so the legs
     * keep pace with the advance.
     */
    private static final int LEGS_FRAME_TICKS = CELLS_PER_STEP * TICKS_PER_MOVE / 3;

    /** The order of painting: each layer goes over the ones before it. */
    private enum Layer { APPLE, BODIES, HEAD, GAME_OVER }

    private final CellGrid cells;
    private final Sound sound;
    /** The entities of each layer. An EnumMap goes through its keys in the order of the enum: the order of painting. */
    private final Map<Layer, List<? extends Entity>> layers = new EnumMap<>(Layer.class);

    private final Sprite headSprite = SpriteBuilder.snakeHead(SCALE);
    private final Sprite bodySprite = SpriteBuilder.snakeBody(SCALE);
    private final Sprite legsSprite = SpriteBuilder.snakeLegs(SCALE);
    private final Sprite explosionSprite = SpriteBuilder.explosion(Palette.LIME, SCALE);
    private final Sprite appleSprite = SpriteBuilder.apple(SCALE);

    Entities(CellGrid cells, Sound sound) {
        this.cells = cells;
        this.sound = sound;
    }

    /** Paints all the entities, layer by layer. In each layer, the first ones go over the others. */
    void paint() {
        for (List<? extends Entity> layer : layers.values()) {
            for (Entity entity : layer.reversed()) {
                entity.paint();
            }
        }
    }

    /** The head of the caterpillar, in the middle of the world. */
    Head head() {
        Head head = new Head();
        layers.put(Layer.HEAD, List.of(head));
        return head;
    }

    /** The segments of the caterpillar, none yet: the ones the rules put in this list are painted. */
    List<Body> bodies() {
        List<Body> bodies = new ArrayList<>();
        layers.put(Layer.BODIES, bodies);
        return bodies;
    }

    /** A new segment behind the tail. */
    Body body(SnakePart tail) {
        return new Body(tail);
    }

    /** An apple; the rules say where. */
    Apple apple() {
        Apple apple = new Apple();
        layers.put(Layer.APPLE, List.of(apple));
        return apple;
    }

    /** The words of the end, in the middle of the screen. */
    GameOver gameOver() {
        GameOver words = new GameOver();
        layers.put(Layer.GAME_OVER, List.of(words));
        return words;
    }

    /**
     * What the head and the segments share: two pieces painted in the same cell, the top and the
     * legs. Both sprites are the whole thirteen cells wide and tall, the top drawn in its top rows
     * and the legs in their bottom rows, so the two pieces line up without any offset between them.
     *
     * <p>It crawls one cell per move, from the centre of a cell of the snake board to the next one.
     * All the parts start and stop together, so they all reach their centres on the same tick.
     * They also explode together.
     */
    abstract class SnakePart extends Entity {
        private enum Piece { TOP, LEGS, EXPLOSION }

        /** Ticks that each frame of the explosion is seen. */
        private static final int EXPLOSION_FRAME_TICKS = 10;

        /** The states: alive, exploding, as long as the frames of its explosion, and gone when it ends. */
        enum State implements Entity.State {
            ALIVE(0), EXPLODING(Drawings.EXPLOSION.length * EXPLOSION_FRAME_TICKS), GONE(0);

            private final int ticks;

            State(int ticks) {
                this.ticks = ticks;
            }

            @Override
            public int duration() {
                return ticks;
            }

            @Override
            public State nextState() {
                return GONE;
            }
        }

        /** The centre it set out from last: where a new segment is born if this is the tail. */
        private int lastColumn;
        private int lastRow;

        private SnakePart(Sprite top) {
            super(Entities.this.cells, TICKS_PER_MOVE, 0);    // still until it is told to walk
            addPiece(Piece.TOP, top, 0, 0);
            addPiece(Piece.LEGS, legsSprite, 0, 0, LEGS_FRAME_TICKS);
            addPiece(Piece.EXPLOSION, explosionSprite, 0, 0, EXPLOSION_FRAME_TICKS);
            setSolid(Piece.EXPLOSION, false);
            setState(State.ALIVE);
        }

        /** It appears in a centre of the board, still. */
        void appear(int column, int row, Direction direction) {
            place(column, row);
            lastColumn = column;
            lastRow = row;
            face(direction);
            halt();
        }

        @Override
        void enter(Entity.State next) {
            switch ((State) next) {
                case ALIVE -> showOnly(Piece.TOP, Piece.LEGS);
                case EXPLODING -> {
                    showOnly(Piece.EXPLOSION);
                    halt();
                }
                case GONE -> showOnly();    // nothing
            }
        }

        /** Sets out from the centre where it is, the way it faces. */
        void walk() {
            lastColumn = (int) column();
            lastRow = (int) row();
            setCellsPerMove(CELLS_PER_MOVE);
        }

        /** Waits in the centre where it is; its legs go on. */
        void halt() {
            setCellsPerMove(0);
        }
    }

    /** The head: it goes where the player asks, turning only in the centres of the snake board. */
    final class Head extends SnakePart {
        /**
         * The way the keys asked to go, waiting for the centre of the cell: the last press wins,
         * and a press against the way the head has come is not recorded at all.
         */
        private Direction next;
        /** The way it set out last. Its first segment is behind, even if the head has turned since, waiting at a wall. */
        private Direction lastWay;
        /** Its steps, two notes in turn: tip, tap. */
        private final Tune steps = new Tune(Instrument.ANT_STEP, 20, Note.E.hz(6), Note.B.hz(5));

        private Head() {
            super(headSprite);
            startLife();
        }

        /** It appears in the middle of the world, looking up: at the start, and after each explosion. */
        void startLife() {
            setState(State.ALIVE);
            appear(CELLS_PER_STEP * (cells.columns() / 2 / CELLS_PER_STEP),
                    CELLS_PER_STEP * (cells.rows() / 2 / CELLS_PER_STEP), Direction.N);
            next = null;
            lastWay = Direction.N;
        }

        @Override
        void enter(Entity.State next) {
            super.enter(next);
            if (next == State.EXPLODING) {
                sound.play(Instrument.EXPLOSION, 600, 750);    // a low noise that dies away
            }
        }

        /** Sets out from a centre, with a step. */
        @Override
        void walk() {
            super.walk();
            lastWay = direction();
            steps.playNext(sound);
        }

        /** One tick, with another step halfway to the next centre. */
        @Override
        boolean step(long iterations) {
            boolean moved = super.step(iterations);
            if (state() == State.ALIVE && (column() + row()) % CELLS_PER_STEP == CELLS_PER_STEP / 2) {
                steps.playNext(sound);
            }
            return moved;
        }

        /**
         * Whether it bites a segment that it touches: only when it is well inside its cell. Two parts
         * of the snake also touch when one turns behind the other, or when they pass side by side.
         */
        boolean bites(Body body) {
            return state() == State.ALIVE
                    && Math.abs(column() - body.column()) <= CELLS_PER_STEP / 2
                    && Math.abs(row() - body.row()) <= CELLS_PER_STEP / 2;
        }

        /**
         * Records the way asked, and turns to whatever was recorded once the head sits in the
         * centre of a cell of the snake board: a press never cuts the stretch already started.
         *
         * @param wanted the way the keys ask for now, or {@code null} when they ask for none
         */
        void steer(Direction wanted) {
            if (wanted != null && wanted != lastWay.opposite()) {
                next = wanted;
            }
            if (next != null && isCentered()) {
                face(next);
                next = null;
            }
        }

        /** Whether it sits in the centre of a cell of the snake board. */
        boolean isCentered() {
            return column() % CELLS_PER_STEP == 0 && row() % CELLS_PER_STEP == 0;
        }

        /** Whether the head sits in the last centred cell of its way, with a wall in front. */
        boolean isAtWall() {
            return switch (direction()) {
                case N -> row() <= TOP_ROW;
                case S -> row() == lastCenter(cells.rows());
                case E -> column() == lastCenter(cells.columns());
                case W -> column() == CELLS_PER_STEP;
                default -> false;
            };
        }

        /** The last centred cell of a world of this size: the last multiple of a board cell that
         * leaves the wall margin. */
        private int lastCenter(int size) {
            return CELLS_PER_STEP * ((size - 1 - wallMargin()) / CELLS_PER_STEP);
        }
    }

    /** A segment of the body: at every centre it turns to the part in front of it. */
    final class Body extends SnakePart {
        /**
         * It is born in the centre the tail comes from, and waits there for the snake to set out again.
         * Until then it does not collide: the head may have just left that very centre.
         */
        private Body(SnakePart tail) {
            super(bodySprite);
            appear(tail.lastColumn, tail.lastRow, tail.direction());
            setSolid(SnakePart.Piece.TOP, false);
            setSolid(SnakePart.Piece.LEGS, false);
            sound.slide(Instrument.BLOP, Note.C.hz(4), Note.C.hz(5), 120);    // it swells and pops out
        }

        /**
         * Sets out to the centre where the part in front of it is. If it is still in this same one,
         * because two segments were born together, it waits for it to leave.
         */
        void follow(SnakePart leader) {
            if (leader.column() == column() && leader.row() == row()) {
                halt();
                return;
            }
            pilot.aimAt((int) leader.column(), (int) leader.row());
            pilot.turnAtOnce();
            walk();
            setSolid(SnakePart.Piece.TOP, true);
            setSolid(SnakePart.Piece.LEGS, true);
        }
    }

    /** The food: an apple, still. */
    final class Apple extends Entity {
        private enum Piece { FRUIT }

        private Apple() {
            super(Entities.this.cells, 1, 0);
            addPiece(Piece.FRUIT, appleSprite, 0, 0);
        }
    }

    /** The words of the end of the game: they grow, with a sad scale going down, and stay there. */
    final class GameOver extends Entity {
        /** The pieces: the words while they grow, one size per frame, and at their full size. */
        private enum Part { GROWING, BIG }

        /** Ticks that each size is seen, and each note lasts. */
        private static final int SIZE_TICKS = 15;

        /** The states: hidden while the game goes on, growing up to six times their size, and still. */
        enum State implements Entity.State {
            HIDDEN(0), GROWING(6 * SIZE_TICKS), BIG(0);

            private final int ticks;

            State(int ticks) {
                this.ticks = ticks;
            }

            @Override
            public int duration() {
                return ticks;
            }

            @Override
            public State nextState() {
                return BIG;
            }
        }

        /** A minor scale going down, one note per size. */
        private final Tune lament = new Tune(Instrument.TROMBONE, 200,
                Note.C.hz(5), Note.A_SHARP.hz(4), Note.G_SHARP.hz(4), Note.G.hz(4), Note.F.hz(4), Note.D_SHARP.hz(4));

        private GameOver() {
            super(Entities.this.cells, 1, 0);    // it never moves
            addPiece(Part.GROWING, SpriteBuilder.gameOver(1, 2, 3, 4, 5, 6), 0, 0, SIZE_TICKS);
            addPiece(Part.BIG, SpriteBuilder.gameOver(6), 0, 0);
            place(cells.columns() / 2, cells.rows() / 2);
            setState(State.HIDDEN);
        }

        /** The words come out, only once. */
        void show() {
            if (state() == State.HIDDEN) {
                setState(State.GROWING);
            }
        }

        @Override
        void enter(Entity.State next) {
            switch ((State) next) {
                case HIDDEN -> showOnly();    // nothing
                case GROWING -> showOnly(Part.GROWING);
                case BIG -> {
                    showOnly(Part.BIG);
                    sound.slide(Instrument.TROMBONE, Note.D.hz(4), Note.C.hz(4), 1000);    // the last sob
                }
            }
        }

        /** While the words grow, a note sounds with each new size. */
        @Override
        boolean step(long iterations) {
            if (state() == State.GROWING && stateTicks() % SIZE_TICKS == 0) {
                lament.playNext(sound);
            }
            return super.step(iterations);
        }
    }
}
