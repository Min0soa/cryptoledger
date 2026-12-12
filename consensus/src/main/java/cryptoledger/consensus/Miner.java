package cryptoledger.consensus;

import cryptoledger.blockchain.*;
import java.util.List;

/** Preuve de travail sur l'en-tête et calcul de la difficulté du prochain bloc. */
public final class Miner {
    public static final int INITIAL_DIFFICULTY = 2;
    private static final long NONCE_LIMIT = 1L << 32;
    private static final int WINDOW = 10;
    private static final long TARGET_MS = 10_000;

    private Miner() {}

    public static Block mine(Block block, int difficulty) {
        if (difficulty < 1 || difficulty > 64 || !block.hasValidMerkleRoot()) {
            throw new IllegalArgumentException("Difficulté ou racine de Merkle invalide");
        }
        BlockHeader h = block.getHeader();
        // La difficulté fait elle-même partie des octets hachés.
        BlockHeader header = new BlockHeader(h.getVersion(), h.getPreviousHash(),
                h.getMerkleRoot(), h.getTimestamp(), difficulty, 0);
        Block mined = new Block(header, block.getTransactions());
        String prefix = "0".repeat(difficulty);
        long start = System.nanoTime();
        for (long nonce = 0; nonce < NONCE_LIMIT; nonce++) {
            header.setNonce(nonce);
            if (mined.computeHash().startsWith(prefix)) {
                System.out.printf("PoW d=%d, nonce=%d, %d essais, %.3f ms%n",
                        difficulty, nonce, nonce + 1, (System.nanoTime() - start) / 1e6);
                return mined;
            }
        }
        throw new IllegalStateException("Tous les nonces de 32 bits ont été essayés");
    }

    public static boolean verify(Block block, int expected) {
        BlockHeader h = block.getHeader();
        return expected >= 1 && expected <= 64 && h.getDifficulty() == expected
                && h.getNonce() >= 0 && h.getNonce() < NONCE_LIMIT
                && block.computeHash().startsWith("0".repeat(expected));
    }

    public static int adjustDifficulty(int current, long actualMs, long targetMs) {
        if (actualMs < targetMs / 2) return current + 1;
        if (actualMs > targetMs * 2) return Math.max(1, current - 1);
        return current;
    }

    /** Pour la première série, le genesis n'a pas de prédécesseur, donc neuf intervalles. */
    public static int nextDifficulty(List<Block> chain) {
        int n = chain.size();
        if (n == 0) return INITIAL_DIFFICULTY;
        BlockHeader last = chain.getLast().getHeader();
        if (n % WINDOW != 0) return last.getDifficulty();
        int start = Math.max(0, n - WINDOW - 1);
        long elapsed = last.getTimestamp() - chain.get(start).getHeader().getTimestamp();
        return adjustDifficulty(last.getDifficulty(), elapsed, (n - 1 - start) * TARGET_MS);
    }
}
