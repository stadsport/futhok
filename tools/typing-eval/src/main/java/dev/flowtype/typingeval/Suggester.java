package dev.flowtype.typingeval;

import java.util.List;

/** What the measurements need from a keyboard's suggestion engine. */
public interface Suggester {
    /** Next-word predictions after previousWord (null at a sentence start), best first. */
    List<String> predict(String previousWord);

    /** Suggestions while typing, best first. xs and ys are the touch points, one per letter. */
    List<String> suggest(String previousWord, String typed, int[] xs, int[] ys);

    /** The word the keyboard commits when the user presses space after typing this. */
    String commit(String previousWord, String typed, int[] xs, int[] ys);

    /** The words for a swipe, best first: the stroke's points and their times from touch-down. */
    default List<String> swipe(String previousWord, Swipes.Stroke stroke) {
        return List.of();
    }
}
