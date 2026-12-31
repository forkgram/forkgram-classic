package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

// [classic] #161: no result before acknowledgements; no false success on failed operations.
public class OwnDeletionCounterTest {
    @Test
    public void deduplicatesAcrossPagesAndKeepsPeersSeparate() {
        OwnDeletionCounter counter = new OwnDeletionCounter();
        assertEquals(Arrays.asList(1, 2), counter.reserve(-100, Arrays.asList(0, -1, 1, 2, 1)));
        assertEquals(Arrays.asList(3), counter.reserve(-100, Arrays.asList(2, 3)));
        assertEquals(Arrays.asList(2), counter.reserve(-101, Arrays.asList(2)));
    }

    @Test
    public void ignoresUnacknowledgedCountsAndWaitsForEveryOperation() {
        OwnDeletionCounter counter = new OwnDeletionCounter();
        counter.begin(); // search
        counter.begin(); // first deletion
        counter.begin(); // second deletion
        assertFalse(counter.finish(true, 0)); // setup
        assertFalse(counter.finish(true, 0)); // search ends
        assertFalse(counter.finish(false, 10)); // failed delete
        assertEquals(0, counter.confirmed());
        assertTrue(counter.finish(true, 12));
        assertEquals(12, counter.confirmed());
        assertFalse(counter.success());
    }

    @Test
    public void waitsForMigratedHistoryAndCountsBothPeers() {
        OwnDeletionCounter counter = new OwnDeletionCounter();
        counter.begin(); // primary search
        counter.begin(); // migrated-history lookup
        assertFalse(counter.finish(true, 0)); // setup
        assertFalse(counter.finish(true, 0)); // primary search
        counter.begin(); // migrated-history search
        assertFalse(counter.finish(true, 0)); // lookup
        counter.begin(); // delete batch
        assertFalse(counter.finish(true, 0)); // search
        assertTrue(counter.finish(true, 9)); // ack
        assertTrue(counter.success());
        assertEquals(9, counter.confirmed());
    }

    @Test
    public void emptySearchCompletesWithZeroAndFailedSearchIsNotSuccess() {
        OwnDeletionCounter empty = new OwnDeletionCounter();
        empty.begin();
        assertFalse(empty.finish(true, 0));
        assertTrue(empty.finish(true, 0));
        assertTrue(empty.success());
        assertEquals(0, empty.confirmed());
        OwnDeletionCounter failed = new OwnDeletionCounter();
        failed.begin();
        assertFalse(failed.finish(true, 0));
        assertTrue(failed.finish(false, 0));
        assertFalse(failed.success());
        assertEquals(0, failed.confirmed());
    }
}
