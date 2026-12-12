package cryptoledger.network;

import cryptoledger.blockchain.Block;
import cryptoledger.consensus.*;
import cryptoledger.transactions.*;
import org.junit.jupiter.api.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class NodeTest {
    private void await(BooleanSupplier condition) throws InterruptedException {
        long limit = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= limit) fail("Délai de propagation dépassé");
            Thread.sleep(10);
        }
    }

    @Test
    void gossipEnTriangle() throws Exception {
        try (Node a = new Node(0); Node b = new Node(0); Node c = new Node(0)) {
            assertTrue(b.connect(a.getPort()));
            await(() -> a.getPeers().size() == 1);
            assertTrue(c.connect(a.getPort()));
            assertTrue(c.getKnownPeers().contains(b.getPort()));
            assertTrue(c.connect(b.getPort()));
            assertFalse(c.connect(b.getPort()));
            var alice = a.wallet("Alice");
            var bob = b.wallet("Bob");
            a.mine(alice.getAddress());
            await(() -> c.getChain().size() == 1 && b.getChain().size() == 1);
            Transaction tx = alice.createTransaction(bob.getAddress(), 100);
            Transaction conflict = alice.createTransaction(c.wallet("C").getAddress(), 100);
            alice.broadcast(tx);
            assertFalse(a.broadcastTransaction(conflict));
            await(() -> b.getPending().size() == 1 && c.getPending().size() == 1);
            assertFalse(c.broadcastTransaction(tx));
            b.mine(alice.getAddress());
            await(() -> c.getChain().size() == 2 && a.getChain().size() == 2);
            assertEquals(100, bob.getBalance());
            assertEquals(a.getUTXOs().getAll(), c.getUTXOs().getAll());
            assertTrue(c.getPending().isEmpty());
            assertFalse(c.broadcastTransaction(conflict));
        }
    }

    @Test
    void synchronisationEtReorganisation() throws Exception {
        try (Node a = new Node(0); Node b = new Node(0)) {
            Block genesis = a.mine("A");
            var wallet = b.wallet("B");
            assertTrue(b.receiveChain(List.of(genesis), b.getPort()));
            b.mine(wallet.getAddress());
            assertEquals(Consensus.REWARD, wallet.getBalance());
            a.mine("C");
            a.mine("C");
            assertTrue(b.connect(a.getPort()));
            await(() -> b.getChain().size() == 3);
            assertEquals(0, wallet.getBalance());
            assertEquals(a.getUTXOs().getAll(), b.getUTXOs().getAll());

            // Observer sur TCP le relais d'une branche à égalité, sans changement de solde.
            try (Socket observer = new Socket(InetAddress.getLoopbackAddress(), b.getPort());
                 ObjectOutputStream out = new ObjectOutputStream(observer.getOutputStream())) {
                observer.setSoTimeout(5000);
                out.writeInt(observer.getLocalPort());
                out.writeObject(new int[0]);
                out.flush();
                ObjectInputStream in = new ObjectInputStream(observer.getInputStream());
                assertEquals(b.getPort(), in.readInt());
                in.readObject(); // Ports connus
                in.readObject(); // Chaîne initiale
                var prefix = a.getChain().subList(0, 2);
                Block rival = Consensus.mineNext(prefix, wallet.getAddress(), List.of());
                assertFalse(b.receiveChain(List.of(genesis, prefix.getLast(), rival), a.getPort()));
                var received = (List<?>) in.readObject();
                assertEquals(rival.computeHash(), ((Block) received.getLast()).computeHash());
                assertEquals(0, wallet.getBalance());
            }
        }
    }

    @Test
    void messagesInvalidesSurTcp() throws Exception {
        try (Node a = new Node(0);
             Socket socket = new Socket(InetAddress.getLoopbackAddress(), a.getPort());
             ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream())) {
            var alice = a.wallet("Alice");
            Block genesis = a.mine(alice.getAddress());
            var tx = alice.createTransaction(a.wallet("Bob").getAddress(), 10);
            var unsigned = new Transaction(List.of(new TransactionInput(
                    genesis.getTransactions().getFirst().getId(), 0)), tx.getOutputs());
            out.writeInt(socket.getLocalPort());
            out.writeObject(new int[0]);
            out.writeObject(unsigned);
            out.writeObject(Transaction.coinbase("B", 1, 1));
            var bad = Consensus.mineNext(List.of(genesis), "B", List.of(unsigned));
            out.writeObject(new ArrayList<>(List.of(genesis, bad)));
            // Ce dernier message valide sert aussi de témoin de lecture des précédents.
            out.writeObject(tx);
            out.flush();
            await(() -> a.getPending().size() == 1);
            assertTrue(a.getPending().getFirst().getInputs().getFirst().isSigned());
            assertEquals(1, a.getChain().size());
            assertEquals(Consensus.REWARD, alice.getBalance());
        }
    }

    @Test
    void huitConnexionsEtFermeture() throws Exception {
        List<Node> clients = new ArrayList<>();
        try (Node seed = new Node(0)) {
            try {
                for (int i = 0; i < 9; i++) {
                    Node client = new Node(0);
                    clients.add(client);
                    assertEquals(i < 8, client.connect(seed.getPort()));
                }
                await(() -> seed.getPeers().size() == 8);
            } finally {
                for (Node client : clients) client.close();
            }
            await(() -> seed.getPeers().isEmpty());
        }
    }

    @Test
    void portReutilisable() throws Exception {
        int port;
        try (Node node = new Node(0)) {
            port = node.getPort();
            assertFalse(node.connect(port));
        }
        try (Node again = new Node(port)) {
            assertTrue(again.getPeers().isEmpty());
        }
    }
}
