package cryptoledger.consensus;

import cryptoledger.blockchain.*;
import cryptoledger.transactions.*;
import cryptoledger.crypto.CryptoUtils;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MinerTest {
    @Test
    void premierNonceEtDoubleHachage() {
        Block block = Miner.mine(Block.genesis(List.of(), 0), 2);
        assertTrue(Miner.verify(block, 2));
        assertFalse(Miner.verify(block, 1));
        long nonce = block.getHeader().getNonce();
        // Même difficulté annoncée, mais un condensé qui ne satisfait pas la cible.
        do {
            block.getHeader().setNonce(block.getHeader().getNonce() + 1);
        } while (block.computeHash().startsWith("00"));
        assertFalse(Miner.verify(block, 2));
        for (long i = 0; i < nonce; i++) {
            block.getHeader().setNonce(i);
            assertFalse(block.computeHash().startsWith("00"));
        }
        block.getHeader().setNonce(1L << 32);
        assertFalse(Miner.verify(block, 2));
        assertThrows(IllegalArgumentException.class, () -> Miner.mine(block, 0));
        assertThrows(IllegalArgumentException.class, () -> Miner.mine(block, 65));
    }

    @Test
    void seuilsStricts() {
        assertEquals(3, Miner.adjustDifficulty(2, 4999, 10000));
        assertEquals(2, Miner.adjustDifficulty(2, 5000, 10000));
        assertEquals(2, Miner.adjustDifficulty(2, 20000, 10000));
        assertEquals(1, Miner.adjustDifficulty(2, 20001, 10000));
        assertEquals(1, Miner.adjustDifficulty(1, 30000, 10000));
    }

    @Test
    void ajustementTousLesDixBlocs() {
        List<Block> chain = new ArrayList<>();
        long time = 0;
        for (int i = 0; i < 20; i++) {
            time += i < 10 ? 1000 : 21000;
            int difficulty = Miner.nextDifficulty(chain);
            assertEquals(i < 10 ? 2 : 3, difficulty);
            chain.add(new Block(new BlockHeader(1, Block.ZERO_HASH, Block.ZERO_HASH,
                    time, difficulty, 0), List.of()));
        }
        assertEquals(2, Miner.nextDifficulty(chain));
    }

    @Test
    void fausseRecompenseOuDifficulte() {
        Transaction reward = Transaction.coinbase("Alice", Consensus.REWARD, 0);
        Block genesis = Block.genesis(List.of(reward), 2);
        assertTrue(Consensus.validate(List.of(Miner.mine(genesis, 1))).isEmpty());
        for (Transaction invalid : List.of(Transaction.coinbase("Alice", Consensus.REWARD + 1, 0),
                Transaction.coinbase("Alice", Consensus.REWARD, 1))) {
            assertTrue(Consensus.validate(List.of(Miner.mine(Block.genesis(List.of(invalid), 2), 2))).isEmpty());
        }
    }

    @Test
    void depensesConcurrentes() {
        var key = CryptoUtils.generateKeyPair();
        Block genesis = Consensus.mineNext(List.of(), CryptoUtils.publicKeyToAddress(key.getPublic()), List.of());
        String id = genesis.getTransactions().getFirst().getId();
        Transaction bob = new Transaction(List.of(new TransactionInput(id, 0)), List.of(new TransactionOutput(10, "Bob")));
        Transaction charlie = new Transaction(List.of(new TransactionInput(id, 0)), List.of(new TransactionOutput(10, "Charlie")));
        bob.signAll(key);
        charlie.signAll(key);
        List<Block> base = List.of(genesis);
        Transaction excessive = new Transaction(List.of(new TransactionInput(id, 0)),
                List.of(new TransactionOutput(Long.MAX_VALUE, "Bob"), new TransactionOutput(1, "Charlie")));
        excessive.signAll(key);
        assertFalse(Consensus.validate(base).orElseThrow().isValid(excessive));
        List<Block> a = List.of(genesis, Consensus.mineNext(base, "A", List.of(bob)));
        List<Block> b = List.of(genesis, Consensus.mineNext(base, "B", List.of(charlie)));
        assertTrue(Consensus.validate(a).isPresent());
        assertTrue(Consensus.validate(b).isPresent());
        assertTrue(Consensus.longerBranch(a, b).isEmpty());
        assertTrue(Consensus.validate(List.of(genesis, Consensus.mineNext(base, "A", List.of(bob, charlie)))).isEmpty());
        List<Block> longer = List.of(genesis, a.getLast(), Consensus.mineNext(a, "A", List.of()));
        var state = Consensus.longerBranch(b, longer).orElseThrow();
        assertEquals(10, state.getBalance("Bob"));
        assertEquals(0, state.getBalance("Charlie"));
        assertFalse(state.isValid(charlie));
        longer.getLast().getTransactions().getFirst().tamper();
        assertTrue(Consensus.longerBranch(b, longer).isEmpty());
    }
}
