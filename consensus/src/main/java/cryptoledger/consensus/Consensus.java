package cryptoledger.consensus;

import cryptoledger.blockchain.*;
import cryptoledger.transactions.*;
import java.util.*;

/** Règles communes aux mineurs, à la synchronisation et au choix d'une branche. */
public final class Consensus {
    public static final long REWARD = 50 * Transaction.SATOSHIS_PER_BTC;

    private Consensus() {}

    /** Rejoue la branche dans un état isolé. Un seul refus invalide toute la branche. */
    public static Optional<UTXOSet> validate(List<Block> chain) {
        UTXOSet state = new UTXOSet();
        try {
            if (!Blockchain.isValidChain(chain)) return Optional.empty();
            long previousTime = 0;
            for (int i = 0; i < chain.size(); i++) {
                Block block = chain.get(i);
                BlockHeader h = block.getHeader();
                if (h.getVersion() != Block.VERSION || h.getTimestamp() < previousTime
                        || !Miner.verify(block, Miner.nextDifficulty(chain.subList(0, i)))) {
                    return Optional.empty();
                }
                previousTime = h.getTimestamp();
                List<Transaction> transactions = block.getTransactions();
                if (transactions.isEmpty() || !validReward(transactions.getFirst(), i)) {
                    return Optional.empty();
                }
                // La récompense devient disponible à partir du bloc suivant.
                for (int j = 1; j < transactions.size(); j++) {
                    Transaction tx = transactions.get(j);
                    if (tx.isCoinbase() || !state.isValid(tx)) return Optional.empty();
                    state.addTransaction(tx);
                }
                state.addTransaction(transactions.getFirst());
            }
            return Optional.of(state);
        } catch (ArithmeticException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static boolean validReward(Transaction tx, int height) {
        if (!tx.isCoinbase() || tx.getOutputs().size() != 1) return false;
        String address = tx.getOutputs().getFirst().getAddress();
        return tx.getId().equals(Transaction.coinbase(address, REWARD, height).getId());
    }

    /** À égalité, on garde la branche locale jusqu'à l'arrivée d'un bloc supplémentaire. */
    public static Optional<UTXOSet> longerBranch(List<Block> local, List<Block> candidate) {
        if (candidate.size() <= local.size()) return Optional.empty();
        if (!local.isEmpty() && !local.getFirst().computeHash().equals(candidate.getFirst().computeHash())) {
            return Optional.empty();
        }
        return validate(candidate);
    }

    public static Block mineNext(List<Block> chain, String address, List<Transaction> payments) {
        List<Transaction> transactions = new ArrayList<>();
        transactions.add(Transaction.coinbase(address, REWARD, chain.size()));
        transactions.addAll(payments);
        String previous = chain.isEmpty() ? Block.ZERO_HASH : chain.getLast().computeHash();
        return Miner.mine(new Block(previous, transactions), Miner.nextDifficulty(chain));
    }
}
