# CryptoLedger — mini-chaîne de blocs

IFT605 / IFT713 — Systèmes répartis et multi-agents, Automne 2026.
Java 21, Maven 3.9, JUnit 5. Aucune bibliothèque Bitcoin externe.

Les cinq modules obligatoires sont terminés. Les 57 tests JUnit couvrent les modules et le scénario intégré.

## Structure

```
cryptoledger-parent/
├── crypto/         Module 1 : SHA-256, engagement, ECDSA, adresses Base58
├── transactions/   Module 3 : UTXO, transactions, script P2PKH
├── blockchain/     Module 2 : arbre de Merkle, blocs, chaîne tamper-evident
├── consensus/      Module 4 : preuve de travail, difficulté, validation des branches
├── network/        Module 5 : nœuds P2P (gossip) et portefeuille
└── demo/           Simulation de double dépense et scénario intégré à quatre nœuds
```

Le module `blockchain` dépend de `transactions`, car un bloc contient des transactions.

## Modules

| Module | Classes | Tests |
|---|---|---|
| 1 — Crypto | `CryptoUtils`, `Base58`, `HashPropertiesDemo` | `CryptoUtilsTest` (12) |
| 2 — Blockchain | `MerkleTree<T>`, `BlockHeader`, `Block`, `Blockchain`, `FondationsDemo` | `MerkleTreeTest` (5), `BlockchainTest` (6) |
| 3 — Transactions | `OutPoint`, `TransactionInput`, `TransactionOutput`, `Transaction`, `UTXOSet`, `Script`, `ScriptInterpreter` | `UTXOSetTest` (10), `ScriptInterpreterTest` (4) |
| 4 — Consensus | `Miner`, `Consensus` | `MinerTest` (5) |
| 5.1 — Réseau P2P | `Node` | `NodeTest` (5) |
| 5.2 — Portefeuille | `Wallet`, `TransactionBroadcaster`, `InsufficientFundsException` | `WalletTest` (7) |
| 5.3 — Démonstration | `DoubleSpendDemo`, `CryptoLedgerDemo` | `DemoTest` (3) |

## Commandes

```bash
mvn test                       # compile tout et lance les tests JUnit 5
mvn -q install -DskipTests     # installe les modules (nécessaire avant exec:java)

# Démonstration des 6 propriétés de SHA-256
mvn -q -pl crypto exec:java -Dexec.mainClass=cryptoledger.crypto.HashPropertiesDemo

# Démonstration des modules 1 à 3 : engagement, trace P2PKH, double dépense,
# tamper-evident et preuve de Merkle
mvn -q -pl blockchain exec:java -Dexec.mainClass=cryptoledger.blockchain.FondationsDemo

# Course entre une branche honnête (70 %) et une branche d'attaquant (30 %)
mvn -q -pl demo exec:java -Dexec.mainClass=cryptoledger.demo.DoubleSpendDemo

# Scénario réseau : nœuds 6001 à 6003, puis synchronisation du nœud 6004
mvn -q -pl demo exec:java -Dexec.mainClass=cryptoledger.demo.CryptoLedgerDemo
```

## Choix de conception

- **Courbe P-256 (JCA standard)** plutôt que secp256k1 : permise par l'énoncé, aucune dépendance supplémentaire.
- **Adresse = Base58(SHA-256(pk))**, comme demandé. `OP_HASH160` utilise la même fonction
  (`CryptoUtils.publicKeyHash`) pour que l'adresse et le script restent cohérents.
  Bitcoin utilise RIPEMD-160(SHA-256(pk)) : simplification mentionnée dans l'analyse critique.
- **Identifiant de transaction sans les signatures** : une signature ECDSA est aléatoire ;
  l'inclure changerait l'id après la signature (malléabilité). Même choix que le txid de SegWit.
- **Coinbase** : la hauteur du bloc fait partie de l'id, sinon deux récompenses identiques
  auraient le même id (problème réel corrigé par BIP-34 dans Bitcoin).
- **Arbre de Merkle à paires triées** : `verifyProof(txHash, proof, root)` ne reçoit pas la position
  de la feuille ; les deux enfants sont donc concaténés dans l'ordre croissant avant le hachage.
  Bitcoin concatène gauche puis droite et transmet la position.
- **Feuille de Merkle = SHA-256 de la transaction complète, signatures comprises** :
  toute modification, même d'une signature, change la racine.
- **`BlockHeader.difficulty`** ajouté aux champs demandés (équivalent du champ « bits » de Bitcoin)
  pour que chaque nœud puisse vérifier la preuve de travail de chaque bloc.
- **Hachage du bloc = SHA-256(SHA-256(en-tête))** : directement utilisable pour la condition de PoW.
- **`UTXOSet.validate`** donne la raison d'un refus (« double dépense », « signature invalide », etc.).
- **Difficulté** : deux zéros hexadécimaux au départ, ajustée tous les dix blocs pour une cible
  de 10 s par bloc (seuils stricts : moins de la moitié → +1, plus du double → −1, minimum 1).
- **Consensus** : `Consensus.validate` rejoue toute une branche dans un ensemble d'UTXO isolé
  (liens, racines de Merkle, PoW, difficulté attendue, récompense de 50 BTC, dépenses) ;
  seule une branche valide **strictement plus longue** remplace la chaîne locale.
- **Gossip** : chaque message est relayé à tous les pairs sauf l'expéditeur ; les identifiants
  des transactions et le hash du sommet des branches déjà vues évitent les boucles.
  Au plus 8 connexions par nœud ; une file d'envoi par pair.

## Démonstration complète sous PowerShell

Depuis la racine du dépôt, laisser les ports locaux 6001 à 6004 libres pour les tests et la démonstration.

```powershell
mvn test
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
$cp = "crypto/target/classes;transactions/target/classes;blockchain/target/classes;consensus/target/classes;network/target/classes;demo/target/classes"
java "-Dstdout.encoding=UTF-8" -cp $cp cryptoledger.demo.CryptoLedgerDemo --tout
```

Avec `--tout`, la commande enchaîne les démonstrations des modules 1 à 3, la simulation de double dépense et le scénario réseau.
Sans cette option, elle lance uniquement le scénario réseau. Les quatre nœuds doivent retrouver les mêmes trois blocs et cinq UTXO.
Le réseau fonctionne sur la boucle locale et conserve ses données en mémoire.
