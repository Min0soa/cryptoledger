package cryptoledger.demo;

import cryptoledger.blockchain.*;
import cryptoledger.consensus.Consensus;
import cryptoledger.network.Node;
import cryptoledger.transactions.*;
import cryptoledger.wallet.Wallet;
import java.util.List;
import java.util.function.BooleanSupplier;
import static cryptoledger.transactions.Transaction.SATOSHIS_PER_BTC;

/** Scénario intégré sur quatre ports locaux, avec vérifications entre les étapes. */
public final class CryptoLedgerDemo {
    private CryptoLedgerDemo() {}

    static void await(BooleanSupplier condition) throws InterruptedException {
        long limit = System.nanoTime() + 10_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= limit) throw new IllegalStateException("Délai réseau dépassé");
            Thread.sleep(15);
        }
    }

    public static void main(String[] args) throws Exception {
        if (List.of(args).contains("--tout")) {
            cryptoledger.crypto.HashPropertiesDemo.main(new String[0]);
            FondationsDemo.main(new String[0]);
            DoubleSpendDemo.main(new String[0]);
        }
        try (Node a = new Node(6001); Node b = new Node(6002); Node c = new Node(6003)) {
            Wallet alice = a.wallet("Alice");
            Wallet bob = b.wallet("Bob");
            Wallet charlie = c.wallet("Charlie");
            if (!b.connect(6001) || !c.connect(6001)) throw new IllegalStateException("Connexion");
            await(() -> a.getPeers().size() == 2);
            System.out.println("Pairs d'Alice " + a.getPeers());
            Block genesis = a.mine(alice.getAddress());
            await(() -> b.getChain().size() == 1 && c.getChain().size() == 1);
            System.out.println("Genesis " + genesis.computeHash() + ", Alice "
                    + Transaction.formatBtc(alice.getBalance()));

            Transaction payment = alice.createTransaction(bob.getAddress(), 10 * SATOSHIS_PER_BTC);
            Transaction conflict = alice.createTransaction(charlie.getAddress(), 10 * SATOSHIS_PER_BTC);
            if (!a.getUTXOs().isValid(conflict)) throw new IllegalStateException("Conflit mal signé");
            System.out.println("Alice → Bob " + payment.getId());
            alice.broadcast(payment);
            await(() -> b.getPending().size() == 1 && c.getPending().size() == 1);
            // Adresse de minage distincte pour isoler les soldes des paiements.
            Wallet rewards = b.wallet("Récompenses");
            b.mine(rewards.getAddress());
            await(() -> a.getChain().size() == 2 && c.getChain().size() == 2);
            Transaction next = bob.createTransaction(charlie.getAddress(), 5 * SATOSHIS_PER_BTC);
            System.out.println("Bob → Charlie " + next.getId());
            bob.broadcast(next);
            await(() -> c.getPending().size() == 1);

            try (Node d = new Node(6004)) {
                if (!d.connect(6001)) throw new IllegalStateException("Seed inaccessible");
                await(() -> d.getChain().size() == 2 && d.getPending().size() == 1);
                System.out.println("6004 découvre " + d.getKnownPeers());
                c.mine(rewards.getAddress());
                await(() -> List.of(a, b, c, d).stream().allMatch(n -> n.getChain().size() == 3));
                if (a.broadcastTransaction(conflict)) throw new IllegalStateException("Double dépense acceptée");
                for (Node node : List.of(a, b, c, d)) {
                    var chain = node.getChain();
                    var utxos = node.getUTXOs().getAll();
                    boolean valid = chain.stream().map(Block::computeHash).toList()
                            .equals(a.getChain().stream().map(Block::computeHash).toList())
                            && Consensus.validate(chain).orElseThrow().getAll().equals(utxos)
                            && utxos.equals(a.getUTXOs().getAll()) && node.getPending().isEmpty();
                    System.out.printf("%d, %d UTXO, cohérence %b%n", node.getPort(), utxos.size(), valid);
                    if (!valid) throw new IllegalStateException("Divergence");
                }
                for (Wallet w : List.of(alice, bob, charlie, rewards)) {
                    System.out.println(w.getOwner() + " " + Transaction.formatBtc(w.getBalance()));
                }
                if (alice.getBalance() != 40 * SATOSHIS_PER_BTC || bob.getBalance() != 5 * SATOSHIS_PER_BTC
                        || charlie.getBalance() != 5 * SATOSHIS_PER_BTC) throw new IllegalStateException("Soldes");
            }
        }
    }
}
