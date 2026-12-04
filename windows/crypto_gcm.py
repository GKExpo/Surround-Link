"""AES-256-GCM AEAD wrapper backed by bundled OpenSSL 3 libcrypto-3-x64.dll."""
import ctypes as c
import os
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parent
EVP_CTRL_GCM_SET_IVLEN = 0x9
EVP_CTRL_GCM_GET_TAG = 0x10
EVP_CTRL_GCM_SET_TAG = 0x11
GCM_KEY_SIZE = 32
GCM_NONCE_SIZE = 12
GCM_TAG_SIZE = 16


def _load_libcrypto():
    candidates = [
        ROOT / "tls" / "libcrypto-3-x64.dll",
        Path(os.environ.get("ProgramFiles", r"C:\Program Files")) / "Git" / "mingw64" / "bin" / "libcrypto-3-x64.dll",
    ]
    openssl = shutil.which("openssl")
    if openssl:
        candidates.append(Path(openssl).resolve().parent / "libcrypto-3-x64.dll")
    for cand in candidates:
        if cand.exists():
            if hasattr(os, "add_dll_directory"):
                os.add_dll_directory(str(cand.parent))
            lib = c.CDLL(str(cand))
            _configure(lib)
            return lib
    raise OSError("libcrypto-3-x64.dll not found")


def _configure(lib):
    lib.EVP_CIPHER_CTX_new.restype = c.c_void_p
    lib.EVP_CIPHER_CTX_free.argtypes = [c.c_void_p]
    lib.EVP_aes_256_gcm.restype = c.c_void_p
    lib.EVP_EncryptInit_ex.argtypes = [c.c_void_p, c.c_void_p, c.c_void_p, c.c_char_p, c.c_char_p]
    lib.EVP_EncryptInit_ex.restype = c.c_int
    lib.EVP_DecryptInit_ex.argtypes = [c.c_void_p, c.c_void_p, c.c_void_p, c.c_char_p, c.c_char_p]
    lib.EVP_DecryptInit_ex.restype = c.c_int
    lib.EVP_CIPHER_CTX_ctrl.argtypes = [c.c_void_p, c.c_int, c.c_int, c.c_void_p]
    lib.EVP_CIPHER_CTX_ctrl.restype = c.c_int
    lib.EVP_EncryptUpdate.argtypes = [c.c_void_p, c.c_char_p, c.POINTER(c.c_int), c.c_char_p, c.c_int]
    lib.EVP_EncryptUpdate.restype = c.c_int
    lib.EVP_EncryptFinal_ex.argtypes = [c.c_void_p, c.c_char_p, c.POINTER(c.c_int)]
    lib.EVP_EncryptFinal_ex.restype = c.c_int
    lib.EVP_DecryptUpdate.argtypes = [c.c_void_p, c.c_char_p, c.POINTER(c.c_int), c.c_char_p, c.c_int]
    lib.EVP_DecryptUpdate.restype = c.c_int
    lib.EVP_DecryptFinal_ex.argtypes = [c.c_void_p, c.c_char_p, c.POINTER(c.c_int)]
    lib.EVP_DecryptFinal_ex.restype = c.c_int


_LIB = _load_libcrypto()
_CIPHER = _LIB.EVP_aes_256_gcm()


class Aes256Gcm:
    """Reusable AES-256-GCM context (thread-confined or externally locked)."""

    def __init__(self, key):
        if len(key) != GCM_KEY_SIZE:
            raise ValueError("AES-256-GCM requires a 32-byte key")
        self.key = bytes(key)
        self._enc_ctx = _LIB.EVP_CIPHER_CTX_new()
        self._dec_ctx = _LIB.EVP_CIPHER_CTX_new()
        if not self._enc_ctx or not self._dec_ctx:
            raise MemoryError("Unable to allocate EVP_CIPHER_CTX")
        if _LIB.EVP_EncryptInit_ex(self._enc_ctx, _CIPHER, None, None, None) != 1:
            raise RuntimeError("EVP_EncryptInit_ex failed")
        if _LIB.EVP_CIPHER_CTX_ctrl(self._enc_ctx, EVP_CTRL_GCM_SET_IVLEN, GCM_NONCE_SIZE, None) != 1:
            raise RuntimeError("SET_IVLEN failed")
        if _LIB.EVP_DecryptInit_ex(self._dec_ctx, _CIPHER, None, None, None) != 1:
            raise RuntimeError("EVP_DecryptInit_ex failed")
        if _LIB.EVP_CIPHER_CTX_ctrl(self._dec_ctx, EVP_CTRL_GCM_SET_IVLEN, GCM_NONCE_SIZE, None) != 1:
            raise RuntimeError("SET_IVLEN failed")

    def close(self):
        if self._enc_ctx:
            _LIB.EVP_CIPHER_CTX_free(self._enc_ctx)
            self._enc_ctx = None
        if self._dec_ctx:
            _LIB.EVP_CIPHER_CTX_free(self._dec_ctx)
            self._dec_ctx = None

    def __del__(self):
        self.close()

    def seal(self, nonce, plaintext, aad=b""):
        if len(nonce) != GCM_NONCE_SIZE:
            raise ValueError("GCM nonce must be 12 bytes")
        ctx = self._enc_ctx
        if _LIB.EVP_EncryptInit_ex(ctx, None, None, self.key, nonce) != 1:
            raise RuntimeError("Encrypt key/nonce init failed")
        outlen = c.c_int(0)
        if aad:
            if _LIB.EVP_EncryptUpdate(ctx, None, c.byref(outlen), aad, len(aad)) != 1:
                raise RuntimeError("AAD failed")
        out = c.create_string_buffer(len(plaintext) + 16)
        if plaintext:
            if _LIB.EVP_EncryptUpdate(ctx, out, c.byref(outlen), plaintext, len(plaintext)) != 1:
                raise RuntimeError("EncryptUpdate failed")
        written = outlen.value
        fin_len = c.c_int(0)
        fin_buf = c.create_string_buffer(16)
        if _LIB.EVP_EncryptFinal_ex(ctx, fin_buf, c.byref(fin_len)) != 1:
            raise RuntimeError("EncryptFinal failed")
        tag = c.create_string_buffer(GCM_TAG_SIZE)
        if _LIB.EVP_CIPHER_CTX_ctrl(ctx, EVP_CTRL_GCM_GET_TAG, GCM_TAG_SIZE, tag) != 1:
            raise RuntimeError("GET_TAG failed")
        return out.raw[:written] + fin_buf.raw[:fin_len.value] + tag.raw

    def open(self, nonce, ciphertext_and_tag, aad=b""):
        if len(nonce) != GCM_NONCE_SIZE or len(ciphertext_and_tag) < GCM_TAG_SIZE:
            raise ValueError("Invalid GCM payload")
        ct = ciphertext_and_tag[:-GCM_TAG_SIZE]
        tag = ciphertext_and_tag[-GCM_TAG_SIZE:]
        ctx = self._dec_ctx
        if _LIB.EVP_DecryptInit_ex(ctx, None, None, self.key, nonce) != 1:
            raise RuntimeError("Decrypt key/nonce init failed")
        outlen = c.c_int(0)
        if aad:
            if _LIB.EVP_DecryptUpdate(ctx, None, c.byref(outlen), aad, len(aad)) != 1:
                raise ValueError("AAD rejected")
        out = c.create_string_buffer(len(ct) + 16)
        if ct:
            if _LIB.EVP_DecryptUpdate(ctx, out, c.byref(outlen), ct, len(ct)) != 1:
                raise ValueError("DecryptUpdate failed")
        written = outlen.value
        if _LIB.EVP_CIPHER_CTX_ctrl(ctx, EVP_CTRL_GCM_SET_TAG, GCM_TAG_SIZE, c.c_char_p(tag)) != 1:
            raise ValueError("SET_TAG failed")
        fin_buf = c.create_string_buffer(16)
        fin_len = c.c_int(0)
        if _LIB.EVP_DecryptFinal_ex(ctx, fin_buf, c.byref(fin_len)) != 1:
            raise ValueError("AES-GCM authentication failed")
        return out.raw[:written] + fin_buf.raw[:fin_len.value]
