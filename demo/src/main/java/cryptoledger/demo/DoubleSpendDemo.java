package cryptoledger.demo;

import cryptoledger.blockchain.Block;
import cryptoledger.consensus.Consensus;
import cryptoledger.transactions.*;
import cryptoledger.wallet.Wallet;
import java.util.*;
import static cryptoledger.transactions.Transaction.SATOSHIS_PER_BTC;

/** Course reproductible entre deux branches issues du même bloc #4. */
public final class DoubleSpendDemo {
    private DoubleSpendDemo() {}

    public static void main(String[] args) {
        UTXOSet state = new UTXOSet();
        Wallet alice = new Wallet("Alice", state);
        Wallet bob = new Wallet("Bob", state);
        Wallet charlie = new Wallet("Charlie", state);
        Wallet honest = new Wallet("Mineur honnête", state);
        Wallet attacker = new Wallet("Attaquant", state);
        List<Block> publicChain = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            String address = i == 0 ? alice.getAddress() : honest.getAddress();
            // Isoler exactement 10 BTC dans la première sortie d'Alice avant la course.
            List<Transaction> preparation = i == 1
                    ? List.of(alice.createTransaction(alice.getAddress(), 10 * SATOSHIS_PER_BTC))
                    : List.of();
            publicChain.add(Consensus.mineNext(publicChain, address, preparation));
            if (i == 0) state.replaceWith(Consensus.validate(publicChain).orElseThrow());
        }
        state.replaceWith(Consensus.validate(publicChain).orElseThrow());
        Transaction toBob = alice.createTransaction(bob.getAddress(), 10 * SATOSHIS_PER_BTC);
        Transaction toCharlie = alice.createTransaction(charlie.getAddress(), 10 * SATOSHIS_PER_BTC);
        OutPoint source = toBob.getInputs().getFirst().getOutPoint();
        if (!source.equals(toCharlie.getInputs().getFirst().getOutPoint())
                || state.get(source).getAmount() != 10 * SATOSHIS_PER_BTC) {
            throw new IllegalStateException("La sortie commune doit valoir 10 BTC");
        }
        System.out.println("Alice signe deux paiements de 10 BTC depuis "
                + toBob.getInputs().getFirst().getOutPoint() + " et "
                + toCharlie.getInputs().getFirst().getOutPoint());

        List<Block> privateChain = new ArrayList<>(publicChain);
        // Le tirage simule la part de puissance. Chaque gagnant doit produire une vraie PoW.
        Random draw = new Random(42);
        while (publicChain.size() - 5 < 6) {
            boolean normal = draw.nextInt(100) < 70;
            List<Block> branch = normal ? publicChain : privateChain;
            Wallet miner = normal ? honest : attacker;
            List<Transaction> payments = branch.size() == 5
                    ? List.of(normal ? toBob : toCharlie) : List.of();
            Block block = Consensus.mineNext(branch, miner.getAddress(), payments);
            System.out.printf("%s (%d %%) #%d %s %s%n", miner.getOwner(), normal ? 70 : 30,
                    branch.size(), block.computeHash(), payments.isEmpty() ? "" : normal ? "→ Bob" : "→ Charlie");
            branch.add(block);
        }
        UTXOSet alternative = Consensus.validate(privateChain).orElseThrow();
        System.out.printf("Branche privée (%d blocs), Charlie reçoit %s%n", privateChain.size(),
                Transaction.formatBtc(alternative.getBalance(charlie.getAddress())));
        UTXOSet accepted = Consensus.longerBranch(privateChain, publicChain).orElseGet(
                () -> Consensus.validate(privateChain).orElseThrow());
        state.replaceWith(accepted);
        System.out.printf("Branche publique (%d blocs, %d confirmations). Soldes retenus "
                + "Bob %s, Charlie %s, attaquant %s%n", publicChain.size(), publicChain.size() - 5,
                Transaction.formatBtc(bob.getBalance()), Transaction.formatBtc(charlie.getBalance()),
                Transaction.formatBtc(attacker.getBalance()));
        if (bob.getBalance() != 10 * SATOSHIS_PER_BTC || charlie.getBalance() != 0
                || attacker.getBalance() != 0 || state.isValid(toCharlie)) {
            throw new IllegalStateException("Résultat inattendu de la course");
        }
    }
}
