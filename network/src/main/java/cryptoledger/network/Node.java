package cryptoledger.network;

import cryptoledger.blockchain.Block;
import cryptoledger.consensus.Consensus;
import cryptoledger.transactions.*;
import cryptoledger.wallet.Wallet;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Nœud local. Chaque pair échange des transactions et des branches sur une liaison TCP. */
public final class Node implements AutoCloseable {
    private static final int MAX_PEERS = 8;
    private static final InetAddress LOCAL = InetAddress.getLoopbackAddress();
    private final ServerSocket server = new ServerSocket();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final Map<Integer, Peer> peers = new HashMap<>();
    private final Set<Integer> known = new HashSet<>();
    private final UTXOSet confirmed = new UTXOSet();
    private final Map<String, Transaction> pending = new LinkedHashMap<>();
    private final Set<String> seenBlocks = new HashSet<>();
    private final Set<String> confirmedIds = new HashSet<>();
    private List<Block> chain = List.of();
    private final int port;

    public Node(int port) throws IOException {
        server.bind(new InetSocketAddress(LOCAL, port));
        this.port = server.getLocalPort();
        workers.submit(this::listen);
    }

    public int getPort() { return port; }
    public synchronized Set<Integer> getPeers() { return Set.copyOf(peers.keySet()); }
    public synchronized Set<Integer> getKnownPeers() { return Set.copyOf(known); }
    public synchronized List<Block> getChain() { return chain; }
    public synchronized List<Transaction> getPending() { return List.copyOf(pending.values()); }
    public UTXOSet getUTXOs() { return confirmed.copy(); }

    public Wallet wallet(String owner) {
        return new Wallet(owner, confirmed, this::broadcastTransaction);
    }

    private void listen() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                if (reserve(socket)) workers.submit(() -> exchange(socket, 0));
            } catch (IOException e) {
                if (!server.isClosed()) System.err.println(e.getMessage());
            }
        }
    }

    /** Les connexions en cours de négociation comptent aussi dans la limite. */
    private synchronized boolean reserve(Socket socket) throws IOException {
        if (server.isClosed() || sockets.size() >= MAX_PEERS) {
            socket.close();
            return false;
        }
        sockets.add(socket);
        return true;
    }

    /** Le seed communique ses pairs. On peut ensuite contacter les ports découverts. */
    public boolean connect(int seed) throws IOException {
        synchronized (this) {
            if (seed == port || peers.containsKey(seed)) return false;
        }
        Socket socket = new Socket();
        if (!reserve(socket)) return false;
        return exchange(socket, seed);
    }

    private boolean exchange(Socket socket, int seed) {
        boolean registered = false;
        try {
            if (seed != 0) socket.connect(new InetSocketAddress(LOCAL, seed), 3000);
            socket.setSoTimeout(3000);
            socket.setTcpNoDelay(true);
            ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
            out.writeInt(port);
            out.writeObject(getPeers().stream().mapToInt(Integer::intValue).toArray());
            out.flush();
            ObjectInputStream in = new ObjectInputStream(socket.getInputStream());
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(
                    "maxdepth=15;maxarray=10000;java.util.ArrayList;java.lang.Object;"
                    + "cryptoledger.blockchain.Block;cryptoledger.blockchain.BlockHeader;"
                    + "cryptoledger.transactions.Transaction;cryptoledger.transactions.TransactionInput;"
                    + "cryptoledger.transactions.TransactionOutput;!*"));
            int remote = in.readInt();
            int[] advertised = (int[]) in.readObject();
            socket.setSoTimeout(0);
            synchronized (this) {
                if (server.isClosed() || remote == port || remote < 1 || remote > 65535
                        || (seed != 0 && remote != seed) || peers.containsKey(remote)) return false;
                known.add(remote);
                for (int p : advertised) {
                    if (p > 0 && p <= 65535 && p != port) known.add(p);
                }
                Peer peer = new Peer(remote, socket);
                peers.put(remote, peer);
                if (!chain.isEmpty()) peer.send(new ArrayList<>(chain));
                pending.values().forEach(peer::send);
                workers.submit(() -> peer.write(out));
                workers.submit(() -> peer.read(in));
                registered = true;
            }
            return true;
        } catch (IOException | ClassNotFoundException | RuntimeException e) {
            return false;
        } finally {
            if (!registered) disconnect(socket);
        }
    }

    private void disconnect(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
        sockets.remove(socket);
    }

    /** Une file par pair évite de bloquer le consensus pendant une écriture réseau. */
    private final class Peer {
        final int remote;
        final Socket socket;
        final BlockingQueue<Object> queue = new LinkedBlockingQueue<>();

        Peer(int remote, Socket socket) {
            this.remote = remote;
            this.socket = socket;
        }

        void send(Object message) { queue.add(message); }

        void write(ObjectOutputStream out) {
            try {
                while (true) {
                    Object message = queue.take();
                    if (message == this) return;
                    out.reset();
                    out.writeObject(message);
                    out.flush();
                }
            } catch (IOException e) {
                disconnect(socket);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        void read(ObjectInputStream in) {
            try {
                while (!socket.isClosed()) {
                    Object message = in.readObject();
                    if (message instanceof Transaction tx) receive(tx, remote);
                    else if (message instanceof ArrayList<?> list) {
                        receiveChain(list.stream().map(Block.class::cast).toList(), remote);
                    } else break;
                }
            } catch (IOException | ClassNotFoundException | RuntimeException e) {
                // Une déconnexion ou un message mal formé termine uniquement cette liaison.
            } finally {
                synchronized (Node.this) { peers.remove(remote, this); }
                disconnect(socket);
                queue.add(this);
            }
        }
    }

    private void relay(Object message, int sender) {
        for (Peer peer : peers.values()) {
            if (peer.remote != sender) peer.send(message);
        }
    }

    public boolean broadcastTransaction(Transaction tx) {
        return receive(tx, port);
    }

    private synchronized boolean receive(Transaction tx, int sender) {
        if (tx == null || tx.isCoinbase() || pending.containsKey(tx.getId())
                || confirmedIds.contains(tx.getId())) return false;
        UTXOSet available = confirmed.copy();
        pending.values().forEach(available::addTransaction);
        UTXOSet.ValidationResult result = available.validate(tx);
        if (!result.valid()) {
            System.out.printf("[Node-%d] Rejet de %s (%s)%n", port, tx.getId(), result.reason());
            return false;
        }
        pending.put(tx.getId(), tx);
        System.out.printf("[Node-%d] Tx %s validée depuis %d, paiement %s%n", port,
                tx.getId(), sender, Transaction.formatBtc(tx.getOutputs().getFirst().getAmount()));
        relay(tx, sender);
        return true;
    }

    public Block mine(String address) {
        List<Block> candidate;
        List<Transaction> payments;
        synchronized (this) {
            candidate = new ArrayList<>(chain);
            payments = getPending();
        }
        Block block = Consensus.mineNext(candidate, address, payments);
        candidate.add(block);
        if (!receiveChain(candidate, port)) throw new IllegalStateException("Bloc non retenu");
        return block;
    }

    /** Sur ce petit réseau, envoyer le préfixe avec le bloc permet de récupérer un fork
     * même si le destinataire n'avait pas retenu son premier bloc à égalité. */
    synchronized boolean receiveChain(List<Block> candidate, int sender) {
        if (candidate.isEmpty()) return false;
        String tip = candidate.getLast().computeHash();
        if (seenBlocks.contains(tip)) return false;
        // Un bloc concurrent valide doit circuler même si notre branche reste en tête.
        if (candidate.size() <= chain.size()) {
            if (candidate.getFirst().computeHash().equals(chain.getFirst().computeHash())
                    && Consensus.validate(candidate).isPresent()) {
                seenBlocks.add(tip);
                relay(new ArrayList<>(candidate), sender);
            }
            return false;
        }
        Optional<UTXOSet> state = Consensus.longerBranch(chain, candidate);
        if (state.isEmpty()) return false;
        seenBlocks.add(tip);
        chain = List.copyOf(candidate);
        confirmedIds.clear();
        for (Block block : chain) {
            for (Transaction tx : block.getTransactions()) confirmedIds.add(tx.getId());
        }
        confirmed.replaceWith(state.get());
        UTXOSet available = confirmed.copy();
        pending.values().removeIf(tx -> {
            if (!available.isValid(tx)) return true;
            available.addTransaction(tx);
            return false;
        });
        System.out.printf("[Node-%d] %d blocs depuis %d, sommet #%d %s (%d paiement(s))%n",
                port, chain.size(), sender, chain.size() - 1, tip,
                chain.getLast().getTransactions().size() - 1);
        relay(new ArrayList<>(chain), sender);
        return true;
    }

    @Override
    public void close() throws IOException {
        server.close();
        synchronized (this) {
            for (Socket socket : List.copyOf(sockets)) disconnect(socket);
        }
        workers.close();
    }
}
