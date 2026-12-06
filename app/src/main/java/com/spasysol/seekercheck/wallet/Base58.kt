package com.spasysol.seekercheck.wallet

/** Minimal Base58 encoder (Bitcoin alphabet) — converts a raw public-key
 *  byte array from Mobile Wallet Adapter into the address string Solana
 *  users recognise. No external dependency, no network. */
object Base58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    fun encode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        var zeros = 0
        while (zeros < input.size && input[zeros] == 0.toByte()) zeros++
        val encoded = StringBuilder()
        val digits = input.copyOf().toMutableList()
        var start = zeros
        while (start < digits.size) {
            var carry = 0
            var i = start
            while (i < digits.size) {
                val v = (digits[i].toInt() and 0xFF) + carry * 256
                digits[i] = (v / 58).toByte()
                carry = v % 58
                i++
            }
            encoded.append(ALPHABET[carry])
            while (start < digits.size && digits[start] == 0.toByte()) start++
        }
        repeat(zeros) { encoded.append('1') }
        return encoded.reverse().toString()
    }
}
