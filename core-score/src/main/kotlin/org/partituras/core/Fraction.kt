package org.partituras.core

import java.math.BigInteger

/** Exact rational value. Durations use QUARTER-NOTE units, never milliseconds. */
data class Fraction private constructor(val numerator: Long, val denominator: Long) : Comparable<Fraction> {
    companion object {
        val ZERO = of(0, 1)
        val ONE = of(1, 1)

        fun of(numerator: Long, denominator: Long = 1): Fraction {
            require(denominator != 0L) { "A fraction cannot have a zero denominator" }
            val a = BigInteger.valueOf(numerator)
            val b = BigInteger.valueOf(denominator)
            val signedA = if (b.signum() < 0) a.negate() else a
            val positiveB = b.abs()
            val gcd = signedA.gcd(positiveB)
            return Fraction(signedA.divide(gcd).longValueExact(), positiveB.divide(gcd).longValueExact())
        }

        private fun fromBig(a: BigInteger, b: BigInteger): Fraction =
            of(a.divide(a.gcd(b)).longValueExact(), b.divide(a.gcd(b)).longValueExact())
    }

    operator fun plus(other: Fraction): Fraction {
        val num = bi(numerator) * bi(other.denominator) + bi(other.numerator) * bi(denominator)
        val den = bi(denominator) * bi(other.denominator)
        return fromBig(num, den)
    }

    operator fun minus(other: Fraction): Fraction =
        fromBig(
            bi(numerator) * bi(other.denominator) - bi(other.numerator) * bi(denominator),
            bi(denominator) * bi(other.denominator)
        )

    operator fun times(other: Fraction): Fraction =
        fromBig(bi(numerator) * bi(other.numerator), bi(denominator) * bi(other.denominator))

    override fun compareTo(other: Fraction): Int =
        (bi(numerator) * bi(other.denominator)).compareTo(bi(other.numerator) * bi(denominator))

    override fun toString(): String = "$numerator/$denominator"
}

private fun bi(value: Long): BigInteger = BigInteger.valueOf(value)
