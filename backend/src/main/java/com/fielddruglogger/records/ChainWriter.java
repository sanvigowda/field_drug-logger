package com.fielddruglogger.records;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ONLY place entries are added to the chain. Every entry (test,
 * correction, analysis) goes through append(), so all of them are numbered,
 * linked, hashed and signed the same way.
 *
 *   1. lock the chain (one writer at a time)
 *   2. seq = last seq + 1;  prev_hash = last record_hash (or 64 zeros for the first)
 *   3. server_timestamp = now (the server's clock is the authoritative one)
 *   4. record_hash = SHA-256( canonical form of everything above + the entry )
 *   5. signature = Ed25519( record_hash ) with the private key
 *   6. INSERT the entry (and the photo, for a TEST)
 */
@Component
public class ChainWriter {

    private final RecordRepository records;
    private final SigningKeys keys;

    public ChainWriter(RecordRepository records, SigningKeys keys) {
        this.records = records;
        this.keys = keys;
    }

    public record Photo(String contentType, byte[] data) {
    }

    /** Joins the caller's transaction, so the lock lasts until everything is saved. */
    @Transactional(propagation = Propagation.REQUIRED)
    public TestRecord append(TestRecord r, Photo photo) {
        records.lockChain();
        var head = records.head();

        if (r.recordId == null) {
            r.recordId = UUID.randomUUID();
        }
        if (r.rootRecordId == null) {
            r.rootRecordId = r.recordId;          // a TEST is its own root
        }
        r.seq = head.map(h -> h.seq() + 1).orElse(1L);
        r.prevHash = head.map(RecordRepository.Head::recordHash).orElse(Canonical.GENESIS_HASH);
        r.serverTimestamp = Canonical.micros(Instant.now());
        r.tReagentAdded = Canonical.micros(r.tReagentAdded);
        r.captureTimestamp = Canonical.micros(r.captureTimestamp);
        r.keyId = keys.activeKeyId();

        r.recordHash = Canonical.sha256Hex(Canonical.of(r));
        r.signature = keys.sign(r.recordHash);

        records.insert(r);
        if (photo != null) {
            records.insertImage(r.recordId, photo.contentType(), r.sha256OriginalImage, photo.data());
        }
        return r;
    }
}
