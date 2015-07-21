import java.util.Arrays;
import java.util.Base64;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * The Feistel class implements a 16-round Feistel network cipher with
 * CBC mode and streaming Base64 file I/O.
 *
 * Happy cow says: "Muuuuuuu.."
 *
 * @author Ben Sabah.
 */
public class Feistel {

	private static final int KEY_SIZE = 8; // 64-bit master key (PC1 selects 56 bits)
	private static final int BLOCK_SIZE = 8;
	private static final int IO_BUFFER_SIZE = 8192;
	private static final long INITIAL_IV = bytesToLong("UUUUUUUU".getBytes(StandardCharsets.UTF_8), 0);

	private static final int[] IP = { 58, 50, 42, 34, 26, 18, 10, 2, 60, 52, 44, 36, 28, 20, 12, 4, 62, 54, 46, 38, 30, 22,
			14, 6, 64, 56, 48, 40, 32, 24, 16, 8, 57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3, 61, 53,
			45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7 };

	private static final int[] IPinverse = { 40, 8, 48, 16, 56, 24, 64, 32, 39, 7, 47, 15, 55, 23, 63, 31, 38, 6, 46, 14, 54,
			22, 62, 30, 37, 5, 45, 13, 53, 21, 61, 29, 36, 4, 44, 12, 52, 20, 60, 28, 35, 3, 43, 11, 51, 19, 59, 27,
			34, 2, 42, 10, 50, 18, 58, 26, 33, 1, 41, 9, 49, 17, 57, 25 };

	private static final int[] E = { 9, 8, 9, 10, 11, 12, 13, 20, 21, 20, 21, 22, 23, 24, 25, 24, 25, 26, 27, 12, 13, 14, 15,
			16, 17, 16, 17, 32, 1, 2, 3, 4, 5, 4, 5, 6, 7, 8, 18, 19, 28, 29, 28, 29, 30, 31, 32, 1 };

	private static final int[] P = { 16, 7, 20, 21, 29, 12, 28, 17, 1, 15, 23, 26, 5, 18, 31, 10, 2, 8, 24, 14, 32, 27, 3, 9,
			19, 13, 30, 6, 22, 11, 4, 25 };

	private static final int[] PC1 = { 57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18, 10, 2, 59, 51, 43, 35, 27, 19,
			11, 3, 60, 52, 44, 36, 63, 55, 47, 39, 31, 23, 15, 7, 62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37, 29,
			21, 13, 5, 28, 20, 12, 4 };

	private static final int[] PC2 = { 14, 17, 11, 24, 1, 5, 3, 28, 15, 6, 21, 10, 23, 19, 12, 4, 26, 8, 16, 7, 27, 20, 13,
			2, 41, 52, 31, 37, 47, 55, 30, 40, 51, 45, 33, 48, 44, 49, 39, 56, 34, 53, 46, 42, 50, 36, 29, 32 };

	private static final int[] keyShift = { 1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1 };

	private static final int[] additionTable = { 1, 2, 1, 0, 2, 1, 1, 2, 2, 0, 1, 0, 2, 0, 1, 2 };

	// Precomputed lookup tables for fast, allocation-free permutations and twistBox.
	private static final int[][] TWIST_LUT = buildTwistLut();
	private static final long[][] IP_LUT = buildPermuteLut(IP, 64);
	private static final long[][] IP_INV_LUT = buildPermuteLut(IPinverse, 64);
	private static final long[][] E_LUT = buildPermuteLut(E, 32);
	private static final long[][] P_LUT = buildPermuteLut(P, 32);

	// Thread-safe sub-key cache keyed by 64-bit key value.
	private static long cachedKeyBits;
	private static long[] cachedSubKeys;

	private static int[][] buildTwistLut() {
		int[][] lut = new int[16][8];
		for (int i = 0; i < 16; i++) {
			for (int piece = 0; piece < 8; piece++) {
				int sum = piece + additionTable[i];
				int b5 = (sum >>> 2) & 1;
				int b6 = (sum >>> 1) & 1;
				int b7 = sum & 1;
				switch (sum % 3) {
				case 0:
					lut[i][piece] = (b7 << 1) | b6;
					break;
				case 1:
					lut[i][piece] = (b7 << 1) | b5;
					break;
				default:
					lut[i][piece] = (b6 << 1) | b5;
					break;
				}
			}
		}
		return lut;
	}

	private static long[][] buildPermuteLut(int[] table, int inputBits) {
		int numBytes = inputBits / 8;
		long[][] lut = new long[numBytes][256];
		for (int byteIdx = 0; byteIdx < numBytes; byteIdx++) {
			int shift = (numBytes - 1 - byteIdx) * 8;
			for (int val = 0; val < 256; val++) {
				long full = ((long) val) << shift;
				lut[byteIdx][val] = permuteBits(full, inputBits, table);
			}
		}
		return lut;
	}

	private static long permuteByteLut(long value, long[][] lut) {
		long result = 0L;
		int numBytes = lut.length;
		for (int i = 0; i < numBytes; i++) {
			int byteVal = (int) ((value >>> ((numBytes - 1 - i) * 8)) & 0xFFL);
			result |= lut[i][byteVal];
		}
		return result;
	}

	private static long permuteBits(long value, int inputBits, int[] table) {
		long result = 0L;
		for (int pos : table) {
			result = (result << 1) | ((value >>> (inputBits - pos)) & 1L);
		}
		return result;
	}

	/**
	 * Reads up to KEY_SIZE bytes from keyPath into a fresh zero-padded 8-byte key array.
	 */
	static byte[] loadKey(String keyPath) throws IOException {
		byte[] key = new byte[KEY_SIZE];
		try (InputStream in = Files.newInputStream(Paths.get(keyPath))) {
			int total = 0;
			while (total < KEY_SIZE) {
				int read = in.read(key, total, KEY_SIZE - total);
				if (read < 0) {
					break;
				}
				total += read;
			}
		}
		return key;
	}

	static void encryptFile(String plainTextPath, String cipherTextPath, byte[] key) throws IOException {
		long[] subKeys = getSubKeys(key);
		byte[] block = new byte[BLOCK_SIZE];
		byte[] outBuf = new byte[BLOCK_SIZE];
		long iv = INITIAL_IV;

		try (InputStream in = new BufferedInputStream(Files.newInputStream(Paths.get(plainTextPath)), IO_BUFFER_SIZE);
				OutputStream rawOut = new BufferedOutputStream(Files.newOutputStream(Paths.get(cipherTextPath)), IO_BUFFER_SIZE);
				OutputStream out = Base64.getEncoder().wrap(rawOut)) {
			while (true) {
				int read = readFully(in, block, BLOCK_SIZE);
				if (read < BLOCK_SIZE) {
					// Apply ISO 7816-4 padding (0x80 followed by 0x00 bytes).
					block[read] = (byte) 0x80;
					Arrays.fill(block, read + 1, BLOCK_SIZE, (byte) 0);
					long encrypted = blockEncryptDecrypt(bytesToLong(block, 0) ^ iv, subKeys, false);
					longToBytes(encrypted, outBuf, 0);
					out.write(outBuf, 0, BLOCK_SIZE);
					break;
				}
				long encrypted = blockEncryptDecrypt(bytesToLong(block, 0) ^ iv, subKeys, false);
				longToBytes(encrypted, outBuf, 0);
				out.write(outBuf, 0, BLOCK_SIZE);
				iv = encrypted;
			}
		}
	}

	static void decryptFile(String cipherTextPath, String plainTextPath, byte[] key) throws IOException {
		try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(Paths.get(plainTextPath)), IO_BUFFER_SIZE)) {
			decryptStream(cipherTextPath, key, (chunk, len) -> out.write(chunk, 0, len));
		}
	}

	static boolean verify(String plainTextPath, String cipherTextPath, byte[] key) throws IOException {
		try (InputStream plainIn = new BufferedInputStream(Files.newInputStream(Paths.get(plainTextPath)), IO_BUFFER_SIZE)) {
			final boolean[] match = { true };
			final byte[] expected = new byte[BLOCK_SIZE];
			decryptStream(cipherTextPath, key, (chunk, len) -> {
				if (!match[0]) {
					return;
				}
				int read = readFully(plainIn, expected, len);
				if (read != len) {
					match[0] = false;
					return;
				}
				for (int i = 0; i < len; i++) {
					if (expected[i] != chunk[i]) {
						match[0] = false;
						return;
					}
				}
			});
			// Ensure plain file has no trailing extra bytes.
			return match[0] && plainIn.read() == -1;
		}
	}

	@FunctionalInterface
	private interface ChunkConsumer {
		void accept(byte[] buf, int len) throws IOException;
	}

	private static void decryptStream(String cipherTextPath, byte[] key, ChunkConsumer consumer) throws IOException {
		long[] subKeys = getSubKeys(key);
		byte[] prevBlock = new byte[BLOCK_SIZE];
		byte[] curBlock = new byte[BLOCK_SIZE];
		byte[] plainBuf = new byte[BLOCK_SIZE];
		long iv = INITIAL_IV;

		try (InputStream rawIn = new BufferedInputStream(Files.newInputStream(Paths.get(cipherTextPath)), IO_BUFFER_SIZE);
				InputStream in = Base64.getDecoder().wrap(rawIn)) {
			int read = readFully(in, prevBlock, BLOCK_SIZE);
			if (read != BLOCK_SIZE) {
				throw new IllegalArgumentException("Ciphertext length must be a non-empty multiple of 8 bytes.");
			}

			while (true) {
				read = readFully(in, curBlock, BLOCK_SIZE);
				long cipherLong = bytesToLong(prevBlock, 0);
				long plainLong = blockEncryptDecrypt(cipherLong, subKeys, true) ^ iv;
				longToBytes(plainLong, plainBuf, 0);
				iv = cipherLong;

				if (read == 0) {
					byte[] unpadded = CoreUtils.removePadding(plainBuf);
					if (unpadded.length > 0) {
						consumer.accept(unpadded, unpadded.length);
					}
					break;
				}
				if (read != BLOCK_SIZE) {
					throw new IllegalArgumentException("Ciphertext length must be a non-empty multiple of 8 bytes.");
				}
				consumer.accept(plainBuf, BLOCK_SIZE);
				byte[] swap = prevBlock;
				prevBlock = curBlock;
				curBlock = swap;
			}
		}
	}

	private static int readFully(InputStream in, byte[] buf, int maxLen) throws IOException {
		int total = 0;
		while (total < maxLen) {
			int read = in.read(buf, total, maxLen - total);
			if (read < 0) {
				break;
			}
			total += read;
		}
		return total;
	}

	private static synchronized long[] getSubKeys(byte[] keyBytes) {
		long keyBits = keyToLong(keyBytes);
		if (cachedSubKeys != null && cachedKeyBits == keyBits) {
			return cachedSubKeys;
		}
		long[] subKeys = new long[16];
		long pc1 = permuteBits(keyBits, 64, PC1);
		int halfMask = (1 << 28) - 1;
		int c = (int) ((pc1 >>> 28) & halfMask);
		int d = (int) (pc1 & halfMask);
		for (int i = 0; i < 16; i++) {
			int shift = keyShift[i];
			c = ((c << shift) | (c >>> (28 - shift))) & halfMask;
			d = ((d << shift) | (d >>> (28 - shift))) & halfMask;
			long cd = (((long) c) << 28) | (d & 0xFFFFFFFFL);
			subKeys[i] = permuteBits(cd, 56, PC2);
		}
		cachedKeyBits = keyBits;
		cachedSubKeys = subKeys;
		return subKeys;
	}

	private static long keyToLong(byte[] keyBytes) {
		if (keyBytes == null) {
			throw new IllegalArgumentException("Key cannot be null.");
		}
		long value = 0L;
		for (int i = 0; i < BLOCK_SIZE; i++) {
			value = (value << 8) | (i < keyBytes.length ? (keyBytes[i] & 0xFFL) : 0L);
		}
		return value;
	}

	private static long twistBox(long input48) {
		long result = 0L;
		for (int i = 0; i < 16; i++) {
			int piece = (int) ((input48 >>> (45 - i * 3)) & 0x7);
			result = (result << 2) | TWIST_LUT[i][piece];
		}
		return result;
	}

	private static int fFunction(int right, long subKey) {
		long expanded = permuteByteLut(Integer.toUnsignedLong(right), E_LUT);
		long twisted = twistBox(expanded ^ subKey);
		return (int) permuteByteLut(twisted, P_LUT);
	}

	private static long blockEncryptDecrypt(long block, long[] subKeys, boolean isDecrypt) {
		long permuted = permuteByteLut(block, IP_LUT);
		int left = (int) (permuted >>> 32);
		int right = (int) permuted;

		for (int i = 0; i < 16; i++) {
			int tmpRight = right;
			right = left ^ fFunction(right, isDecrypt ? subKeys[15 - i] : subKeys[i]);
			left = tmpRight;
		}

		long combined = (((long) right) << 32) | Integer.toUnsignedLong(left);
		return permuteByteLut(combined, IP_INV_LUT);
	}

	/**
	 * Encrypts input using CBC mode with the fixed initial IV ("UUUUUUUU").
	 */
	public static byte[] encrypt(byte[] input, byte[] key) {
		int padLen = BLOCK_SIZE - (input.length % BLOCK_SIZE);
		int totalLen = input.length + padLen;
		byte[] padded = Arrays.copyOf(input, totalLen);
		padded[input.length] = (byte) 0x80;

		long[] subKeys = getSubKeys(key);
		byte[] result = new byte[totalLen];
		long iv = INITIAL_IV;

		for (int offset = 0; offset < totalLen; offset += BLOCK_SIZE) {
			long block = bytesToLong(padded, offset);
			long encrypted = blockEncryptDecrypt(block ^ iv, subKeys, false);
			longToBytes(encrypted, result, offset);
			iv = encrypted;
		}
		return result;
	}

	/**
	 * Decrypts ciphertext produced by {@link #encrypt}.
	 */
	public static byte[] decrypt(byte[] input, byte[] key) {
		if (input == null || input.length == 0 || (input.length & 7) != 0) {
			throw new IllegalArgumentException("Ciphertext length must be a non-empty multiple of 8 bytes.");
		}

		long[] subKeys = getSubKeys(key);
		byte[] result = new byte[input.length];
		long iv = INITIAL_IV;

		for (int offset = 0; offset < input.length; offset += BLOCK_SIZE) {
			long cipherBlock = bytesToLong(input, offset);
			long plainBlock = blockEncryptDecrypt(cipherBlock, subKeys, true) ^ iv;
			longToBytes(plainBlock, result, offset);
			iv = cipherBlock;
		}
		return CoreUtils.removePadding(result);
	}

	private static long bytesToLong(byte[] bytes, int offset) {
		long value = 0L;
		for (int i = 0; i < BLOCK_SIZE; i++) {
			value = (value << 8) | (bytes[offset + i] & 0xFFL);
		}
		return value;
	}

	private static void longToBytes(long value, byte[] out, int offset) {
		for (int i = 7; i >= 0; i--) {
			out[offset + i] = (byte) (value & 0xFFL);
			value >>>= 8;
		}
	}
}
