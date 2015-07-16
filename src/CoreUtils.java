import java.util.Arrays;

/**
 * Utilities class for padding removal.
 *
 * Happy cow says: "Muuuuuuu.."
 *
 * @author Ben Sabah.
 */
class CoreUtils {

	/**
	 * Removes ISO/IEC 7816-4 style 0x80 0x00... padding from a decrypted buffer.
	 *
	 * @throws IllegalArgumentException if the buffer has invalid padding.
	 */
	static byte[] removePadding(byte[] byteArr) {
		if (byteArr == null || byteArr.length == 0) {
			throw new IllegalArgumentException("Invalid padding: empty decrypted buffer.");
		}
		int i = byteArr.length - 1;
		while (i >= 0 && byteArr[i] == 0) {
			i--;
		}
		if (i < 0 || byteArr[i] != (byte) 0x80) {
			throw new IllegalArgumentException("Invalid padding or wrong key.");
		}
		return Arrays.copyOf(byteArr, i);
	}
}
