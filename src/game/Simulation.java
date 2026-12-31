package game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import game.Entities.Apple;
import game.Entities.Body;
import game.Entities.GameOver;
import game.Entities.Head;
import game.Entities.SnakePart;

/**
 * The rules of the game, to be replaced when building another one. The animation loop of
 * {@link Game} calls {@link #step} on every tick and {@link #paint} on every picture into the
 * grid. How each thing looks, moves and sounds is in its own class, in {@link Entities}.
 *
 * <p>A caterpillar crawls over a board of cells of {@link Entities#CELLS_PER_STEP} and grows with each
 * apple it eats. If it bites itself it loses a life. The arrows or WASD turn it.
 */
final class Simulation {
    private final CellGrid cells;
    private final Entities entities;
    private final Sound sound;
    private final Keyboard keyboard;
    private final Mouse mouse;
    private final Random random = new Random();
    private final Head head;
    private final Apple apple;
    /** The segments, from the one behind the head to the tail. */
    private final List<Body> bodies;
    private final Scoreboard scoreboard;
    private final GameOver gameOver;
    private int score;
    private int lives = 3;

    Simulation(CellGrid cells, Sound sound, Keyboard keyboard, Mouse mouse) {
        this.cells = cells;
        this.sound = sound;
        this.keyboard = keyboard;
        this.mouse = mouse;
        sound.stopAll();
        scoreboard = new Scoreboard(cells);
        entities = new Entities(cells, sound);
        head = entities.head();
        bodies = entities.bodies();
        apple = entities.apple();
        gameOver = entities.gameOver();
        placeApple();
        // The head reaches the apple: the snake grows behind the tail, the score goes up, and the apple goes somewhere else.
        head.onCollision(List.of(apple), eaten -> {
            SnakePart tail = bodies.isEmpty() ? head : bodies.get(bodies.size() - 1);
            bodies.add(entities.body(tail));
            score += 10;
            placeApple();
        });
        // The head bites a segment: the whole snake explodes, and it costs a life.
        head.onCollision(bodies, body -> {
            if (!head.bites(body)) {
                return;    // it only brushes against it, or it has already bitten another
            }
            lives--;
            head.setState(SnakePart.State.EXPLODING);
            bodies.forEach(each -> each.setState(SnakePart.State.EXPLODING));
        });
    }

    void step(long iterations) {
        gameOver.step(iterations);
        if (isOver()) {
            sound.stopAll();
            gameOver.show();
            return;
        }
        if (head.state() == SnakePart.State.EXPLODING) {
            explode(iterations);
            return;
        }
        head.steer(directionOf(keyboard.lastPressed()));
        if (head.isCentered()) {
            leaveCentre();
        }
        head.step(iterations);
        for (Body body : bodies) {
            body.step(iterations);
        }
    }

    /** One tick of the explosion. When it ends the head starts again, alone, if there are lives left. */
    private void explode(long iterations) {
        head.step(iterations);
        for (Body body : bodies) {
            body.step(iterations);
        }
        if (head.state() == SnakePart.State.GONE) {
            bodies.clear();
            if (lives > 0) {
                head.startLife();
            }
        }
    }

    /** The game ends with the last life, once the explosion of the snake has been seen. */
    private boolean isOver() {
        return head.state() == SnakePart.State.GONE;
    }

    /**
     * The whole snake is in the centres of its cells: each segment sets out to the one in front, all
     * together, or all wait if the head has a wall in front.
     */
    private void leaveCentre() {
        if (head.isAtWall()) {
            head.halt();
            bodies.forEach(Body::halt);
            return;
        }
        SnakePart leader = head;
        for (Body body : bodies) {
            body.follow(leader);
            leader = body;
        }
        head.walk();
    }

    /** Takes the apple to any centre of the board where it does not touch the snake. If none is left, it is hidden. */
    private void placeApple() {
        int step = Entities.CELLS_PER_STEP;
        List<int[]> free = new ArrayList<>();
        for (int row = Entities.TOP_ROW; row + step / 2 < cells.rows(); row += step) {
            for (int column = step; column + step / 2 < cells.columns(); column += step) {
                if (!isOnSnake(column, row)) {
                    free.add(new int[] {column, row});
                }
            }
        }
        if (free.isEmpty()) {
            apple.showOnly();    // nothing
            return;
        }
        int[] centre = free.get(random.nextInt(free.size()));
        apple.place(centre[0], centre[1]);
    }

    /** Whether something in this centre of the board would share cells with the snake, even one between two centres. */
    private boolean isOnSnake(int column, int row) {
        return isOver(head, column, row) || bodies.stream().anyMatch(body -> isOver(body, column, row));
    }

    private static boolean isOver(SnakePart part, int column, int row) {
        return Math.abs(part.column() - column) < Entities.CELLS_PER_STEP
                && Math.abs(part.row() - row) < Entities.CELLS_PER_STEP;
    }

    /** The direction a key asks for; no key at all, or one that is not a direction, asks for none. */
    private static Direction directionOf(Keyboard.Key key) {
        if (key == null) {
            return null;
        }
        return switch (key) {
            case UP, W -> Direction.N;
            case RIGHT, D -> Direction.E;
            case DOWN, S -> Direction.S;
            case LEFT, A -> Direction.W;
            case SPACE -> null;
        };
    }

    /** Paints the whole picture into the grid: the entities and the scoreboard over the background, and the images on top. */
    void paint() {
        entities.paint();
        scoreboard.paint(score, lives);
        cells.paint();    // mixes the layers: all that has been stamped until now
        paintImages();
    }

    /** The place to stamp images, over the picture already mixed: they have colours of their own. This game has none. */
    private void paintImages() {
    }
}
