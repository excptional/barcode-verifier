package com.example.barcodeverifier.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

class EventRow(val value: String, val status: String, val timestamp: Long)

class SessionSummary(
    val sessionId: Long = 0,
    val batchId: Long,
    val batchName: String,
    val orderId: String?,
    val shipperName: String?,
    val shipperCompany: String?,
    val startedAt: Long,
    val endedAt: Long,
    val verified: Int,
    val invalid: Int,
    val duplicate: Int,
    val expired: Int,
    val totalExpected: Int,
    val events: List<EventRow>
) {
    fun toCsv(): String {
        val sb = StringBuilder("timestamp,status,value\n")
        for (e in events) {
            sb.append(e.timestamp).append(',').append(e.status).append(',')
                .append('"').append(e.value.replace("\"", "\"\"")).append("\"\n")
        }
        return sb.toString()
    }
}

class Repository(private val db: AppDatabase) {
    private val dao get() = db.dao()
    val batches = dao.batches()
    val sessions = dao.sessions()
    val messages = dao.messages()

    suspend fun batch(id: Long) = dao.batch(id)
    suspend fun codes(batchId: Long): List<String> = dao.codes(batchId)

    /** One code per line. Blank lines ignored, duplicates removed. */
    suspend fun importBatch(name: String, input: InputStream): Long = withContext(Dispatchers.IO) {
        val codes = input.bufferedReader().useLines(::parseCodes)
        require(codes.isNotEmpty()) { "File contains no codes" }
        insertBatch(name, codes)
    }

    suspend fun createBatch(name: String, codesText: String): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Enter a batch name" }
        val codes = parseCodes(codesText.lineSequence())
        require(codes.isNotEmpty()) { "Enter at least one code" }
        insertBatch(cleanName, codes)
    }

    suspend fun updateBatch(id: Long, name: String, codesText: String) = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Enter a batch name" }
        val codes = parseCodes(codesText.lineSequence())
        require(codes.isNotEmpty()) { "A batch must contain at least one code" }
        db.withTransaction {
            dao.updateBatch(id, cleanName, codes.size)
            dao.deleteCodes(id)
            for (chunk in codes.chunked(5000)) {
                dao.insertCodes(chunk.map { ValidCodeEntity(id, it) })
            }
        }
    }

    private fun parseCodes(lines: Sequence<String>): List<String> =
        LinkedHashSet<String>().apply {
            lines.forEach { line ->
                val code = line.trimStart('\uFEFF').trim().trim('"')
                if (code.isNotEmpty()) add(code)
            }
        }.toList()

    private suspend fun insertBatch(name: String, codes: List<String>): Long = db.withTransaction {
        val id = dao.insertBatch(
            BatchEntity(name = name.trim().ifEmpty { "Untitled batch" }, createdAt = System.currentTimeMillis(), codeCount = codes.size)
        )
        for (chunk in codes.chunked(5000)) {
            dao.insertCodes(chunk.map { ValidCodeEntity(id, it) })
        }
        id
    }

    suspend fun deleteBatch(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteCodes(id)
            dao.deleteBatch(id)
        }
    }

    suspend fun deleteSession(sessionId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteEventsForSession(sessionId)
            dao.deleteMessagesForSession(sessionId)
            dao.deleteSessionRecord(sessionId)
        }
    }

    suspend fun saveSession(batchId: Long, summary: SessionSummary): Long = withContext(Dispatchers.IO) {
        db.withTransaction {
            val sid = dao.insertSession(
                SessionEntity(
                    batchId = batchId,
                    orderId = summary.orderId,
                    shipperName = summary.shipperName,
                    shipperCompany = summary.shipperCompany,
                    receivedCount = summary.verified,
                    totalCount = summary.totalExpected,
                    startedAt = summary.startedAt,
                    endedAt = summary.endedAt
                )
            )
            for (chunk in summary.events.chunked(2000)) {
                dao.insertEvents(chunk.map { ScanEventEntity(sessionId = sid, value = it.value, status = it.status, timestamp = it.timestamp) })
            }
            sid
        }
    }

    suspend fun saveMessage(sessionId: Long, shipperName: String, shipperCompany: String, body: String) = withContext(Dispatchers.IO) {
        dao.insertMessage(
            MessageEntity(
                sessionId = sessionId,
                shipperName = shipperName,
                shipperCompany = shipperCompany,
                messageBody = body,
                sentAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getSessionSummary(sessionId: Long): SessionSummary? = withContext(Dispatchers.IO) {
        val s = dao.session(sessionId) ?: return@withContext null
        val b = dao.batch(s.batchId)
        val events = dao.eventsForSession(sessionId)
        val eventRows = events.map { EventRow(it.value, it.status, it.timestamp) }
        val verified = eventRows.count { it.status == "VERIFIED" }
        val invalid = eventRows.count { it.status == "INVALID" }
        val duplicate = eventRows.count { it.status == "DUPLICATE" }
        val expired = eventRows.count { it.status == "EXPIRED" }
        SessionSummary(
            sessionId = s.id,
            batchId = s.batchId,
            batchName = b?.name ?: "Batch ${s.batchId}",
            orderId = s.orderId,
            shipperName = s.shipperName,
            shipperCompany = s.shipperCompany,
            startedAt = s.startedAt,
            endedAt = s.endedAt ?: s.startedAt,
            verified = verified,
            invalid = invalid,
            duplicate = duplicate,
            expired = expired,
            totalExpected = s.totalCount,
            events = eventRows
        )
    }
}
