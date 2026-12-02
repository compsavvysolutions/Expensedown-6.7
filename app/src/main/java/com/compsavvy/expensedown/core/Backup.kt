package com.compsavvy.expensedown.core

import com.compsavvy.expensedown.data.Txn
import org.json.JSONArray
import org.json.JSONObject

/** Backup / restore of all entries as one JSON file (move to a new phone, keep a copy in Drive...). */
object Backup {
    fun toJson(list: List<Txn>): String {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().put("amount", t.amount).put("type", t.type).put("merchant", t.merchant)
                    .put("category", t.category).put("note", t.note).put("date", t.dateMillis).put("source", t.source)
            )
        }
        return JSONObject().put("app", "ExpenceDown").put("version", 1).put("entries", arr).toString(2)
    }

    fun fromJson(json: String): List<Txn> {
        val arr = JSONObject(json).getJSONArray("entries")
        val out = ArrayList<Txn>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val amount = o.optDouble("amount", 0.0)
            if (amount <= 0.0) continue
            out.add(
                Txn(
                    amount = amount, type = if (o.optString("type") == "INCOME") "INCOME" else "EXPENSE",
                    merchant = o.optString("merchant", "Entry"), category = o.optString("category", "Others"),
                    note = o.optString("note", ""), dateMillis = o.optLong("date", System.currentTimeMillis()),
                    source = o.optString("source", "BACKUP")
                )
            )
        }
        return out
    }
}
