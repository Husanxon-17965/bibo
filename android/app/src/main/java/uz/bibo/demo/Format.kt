package uz.bibo.demo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun uzs(amount: Int): String = String.format(Locale.US, "%,d UZS", amount)

fun clock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

fun dayKey(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

fun dateTime(ms: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.US).format(Date(ms))
