from cryptography.hazmat.primitives import hpke
from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PublicKey
from nacl.public import PublicKey, SealedBox

# iPhones: HPKE (RFC 9180), base mode, DHKEM(X25519, HKDF-SHA256), HKDF-SHA256, ChaCha20-Poly1305.
# The same suite as CryptoKit's HPKE.Ciphersuite.Curve25519_SHA256_ChachaPoly, so the app opens
# it with Apple's own encryption and needs no third-party crypto library (export compliance:
# docs/app-store.md). The info strings keep a push from being replayed as a manage secret.
HPKE_SUITE = hpke.Suite(hpke.KEM.X25519, hpke.KDF.HKDF_SHA256, hpke.AEAD.CHACHA20_POLY1305)
HPKE_INFO_PUSH = b"freqdroid push v2"
HPKE_INFO_MANAGE_SECRET = b"freqdroid manage secret v2"

# The `v` field of a push: 1 is a sealed box (Android), 2 is HPKE (iPhone).
VERSION_SEALED_BOX = "1"
VERSION_HPKE = "2"


def seal(pubkey_bytes: bytes, plaintext: bytes) -> bytes:
    """Encrypt with NaCl sealed box (X25519 + XSalsa20-Poly1305). Android.

    Output layout: ephemeral_pubkey (32B) || ciphertext || Poly1305 tag (16B).
    """
    return SealedBox(PublicKey(pubkey_bytes)).encrypt(plaintext)


def seal_hpke(pubkey_bytes: bytes, plaintext: bytes, info: bytes) -> bytes:
    """Encrypt with single-shot HPKE to an X25519 public key. iPhone.

    Output layout: encapsulated key (32B) || ciphertext || ChaCha20-Poly1305 tag (16B), the
    same size as a sealed box.
    """
    return HPKE_SUITE.encrypt(plaintext, X25519PublicKey.from_public_bytes(pubkey_bytes), info)


def seal_for(platform: str, pubkey_bytes: bytes, plaintext: bytes, info: bytes) -> tuple[bytes, str]:
    """Seal for a device of `platform`: (ciphertext, the push's `v`). `info` only applies to HPKE."""
    if platform in ("ios", "ios-sandbox"):
        return seal_hpke(pubkey_bytes, plaintext, info), VERSION_HPKE
    return seal(pubkey_bytes, plaintext), VERSION_SEALED_BOX
