/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2026  Haoke Community Optimization
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package souch.smp.update;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.math.BigInteger;
import java.security.MessageDigest;

/**
 * Pure-Java RFC 8032 Ed25519 signature verifier.
 * Runs identically across Android API 14-37 and JVM unit tests with zero native libraries
 * and zero third-party dependencies.
 */
public final class Ed25519Verifier {

    private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger L = BigInteger.ONE.shiftLeft(252)
            .add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger D = BigInteger.valueOf(-121665)
            .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
    private static final BigInteger D2 = D.shiftLeft(1).mod(P);
    private static final BigInteger SQRT_M1 = BigInteger.valueOf(2)
            .modPow(P.subtract(BigInteger.ONE).shiftRight(2), P);
    private static final BigInteger EXP_P3_8 = P.add(BigInteger.valueOf(3)).shiftRight(3);

    private static final BigInteger BY = BigInteger.valueOf(4)
            .multiply(BigInteger.valueOf(5).modInverse(P)).mod(P);
    private static final BigInteger BX = recoverX(BY, false);
    private static final ExtPoint BASE = ExtPoint.fromAffine(BX, BY);
    private static final ExtPoint NEUTRAL = new ExtPoint(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO);

    private Ed25519Verifier() {
    }

    /**
     * Verifies an RFC 8032 Ed25519 signature (64 bytes) against a 32-byte raw public key
     * and exact message bytes. Rejects non-canonical encodings and malleable S >= L.
     */
    public static boolean verify(@NonNull byte[] publicKey32, @NonNull byte[] message, @NonNull byte[] signature64) {
        if (publicKey32.length != 32 || signature64.length != 64) {
            return false;
        }
        try {
            ExtPoint aPoint = decodePoint(publicKey32);
            if (aPoint == null) {
                return false;
            }
            byte[] rBytes = new byte[32];
            byte[] sBytes = new byte[32];
            System.arraycopy(signature64, 0, rBytes, 0, 32);
            System.arraycopy(signature64, 32, sBytes, 0, 32);

            ExtPoint rPoint = decodePoint(rBytes);
            if (rPoint == null) {
                return false;
            }
            BigInteger s = fromLittleEndianUnsigned(sBytes);
            if (s.signum() < 0 || s.compareTo(L) >= 0) {
                return false;
            }

            MessageDigest sha512 = MessageDigest.getInstance("SHA-512");
            sha512.update(rBytes);
            sha512.update(publicKey32);
            sha512.update(message);
            byte[] hDigest = sha512.digest();
            BigInteger k = fromLittleEndianUnsigned(hDigest).mod(L);

            ExtPoint lhs = scalarMul(BASE, s);
            ExtPoint rhs = add(rPoint, scalarMul(aPoint, k));
            return pointsEqual(lhs, rhs);
        } catch (Throwable t) {
            return false;
        }
    }

    @Nullable
    private static ExtPoint decodePoint(@NonNull byte[] enc) {
        if (enc.length != 32) return null;
        boolean signBit = (enc[31] & 0x80) != 0;
        byte[] yBytes = enc.clone();
        yBytes[31] &= 0x7F;
        BigInteger y = fromLittleEndianUnsigned(yBytes);
        if (y.compareTo(P) >= 0) {
            return null;
        }
        BigInteger x = recoverX(y, signBit);
        if (x == null) {
            return null;
        }
        BigInteger x2 = x.multiply(x).mod(P);
        BigInteger y2 = y.multiply(y).mod(P);
        BigInteger lhs = y2.subtract(x2).mod(P);
        BigInteger rhs = BigInteger.ONE.add(D.multiply(x2).mod(P).multiply(y2)).mod(P);
        if (!lhs.equals(rhs)) {
            return null;
        }
        return ExtPoint.fromAffine(x, y);
    }

    @Nullable
    private static BigInteger recoverX(@NonNull BigInteger y, boolean signBit) {
        BigInteger y2 = y.multiply(y).mod(P);
        BigInteger u = y2.subtract(BigInteger.ONE).mod(P);
        BigInteger v = D.multiply(y2).add(BigInteger.ONE).mod(P);
        if (v.signum() == 0) {
            return null;
        }
        BigInteger x2 = u.multiply(v.modInverse(P)).mod(P);
        if (x2.signum() == 0) {
            return signBit ? null : BigInteger.ZERO;
        }
        BigInteger x = x2.modPow(EXP_P3_8, P);
        if (!x.multiply(x).mod(P).equals(x2)) {
            x = x.multiply(SQRT_M1).mod(P);
        }
        if (!x.multiply(x).mod(P).equals(x2)) {
            return null;
        }
        if (x.testBit(0) != signBit) {
            x = P.subtract(x).mod(P);
        }
        return x;
    }

    @NonNull
    private static ExtPoint add(@NonNull ExtPoint p1, @NonNull ExtPoint p2) {
        BigInteger a = p1.y.subtract(p1.x).multiply(p2.y.subtract(p2.x)).mod(P);
        BigInteger b = p1.y.add(p1.x).multiply(p2.y.add(p2.x)).mod(P);
        BigInteger c = p1.t.multiply(D2).mod(P).multiply(p2.t).mod(P);
        BigInteger d = p1.z.multiply(p2.z).shiftLeft(1).mod(P);
        BigInteger e = b.subtract(a).mod(P);
        BigInteger f = d.subtract(c).mod(P);
        BigInteger g = d.add(c).mod(P);
        BigInteger h = b.add(a).mod(P);
        BigInteger x3 = e.multiply(f).mod(P);
        BigInteger y3 = g.multiply(h).mod(P);
        BigInteger t3 = e.multiply(h).mod(P);
        BigInteger z3 = f.multiply(g).mod(P);
        return new ExtPoint(x3, y3, z3, t3);
    }

    @NonNull
    private static ExtPoint scalarMul(@NonNull ExtPoint point, @NonNull BigInteger scalar) {
        ExtPoint acc = NEUTRAL;
        ExtPoint cur = point;
        int bitLen = scalar.bitLength();
        for (int i = 0; i < bitLen; i++) {
            if (scalar.testBit(i)) {
                acc = add(acc, cur);
            }
            cur = add(cur, cur);
        }
        return acc;
    }

    private static boolean pointsEqual(@NonNull ExtPoint p1, @NonNull ExtPoint p2) {
        BigInteger x1z2 = p1.x.multiply(p2.z).mod(P);
        BigInteger x2z1 = p2.x.multiply(p1.z).mod(P);
        BigInteger y1z2 = p1.y.multiply(p2.z).mod(P);
        BigInteger y2z1 = p2.y.multiply(p1.z).mod(P);
        return x1z2.equals(x2z1) && y1z2.equals(y2z1);
    }

    @NonNull
    private static BigInteger fromLittleEndianUnsigned(@NonNull byte[] le) {
        byte[] be = new byte[le.length];
        for (int i = 0; i < le.length; i++) {
            be[i] = le[le.length - 1 - i];
        }
        return new BigInteger(1, be);
    }

    private static final class ExtPoint {
        final BigInteger x;
        final BigInteger y;
        final BigInteger z;
        final BigInteger t;

        ExtPoint(BigInteger x, BigInteger y, BigInteger z, BigInteger t) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.t = t;
        }

        static ExtPoint fromAffine(BigInteger x, BigInteger y) {
            return new ExtPoint(x, y, BigInteger.ONE, x.multiply(y).mod(P));
        }
    }
}
