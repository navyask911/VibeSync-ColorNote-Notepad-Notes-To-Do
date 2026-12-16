package com.vibesync.shared.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

/** The only ordinary SQLite test fixture is in-memory and never writes a database file. */
internal class TestSqlDatabase : SqlDatabase {
    private val connection: SQLiteConnection = BundledSQLiteDriver().open(":memory:")

    override fun execute(sql: String, arguments: List<SqlValue>) {
        connection.prepare(sql).use { statement ->
            bind(statement, arguments)
            statement.step()
            // Statements used here are schema, PRAGMA, or write commands and return no row sets.
        }
    }

    override fun query(sql: String, arguments: List<SqlValue>): List<SqlRow> =
        connection.prepare(sql).use { statement ->
            bind(statement, arguments)
            buildList {
                while (statement.step()) {
                    val values = linkedMapOf<String, SqlValue>()
                    for (index in 0 until statement.getColumnCount()) {
                        val value = when {
                            statement.isNull(index) -> SqlValue.Null
                            statement.getColumnType(index) == 1 -> SqlValue.Number(statement.getLong(index))
                            statement.getColumnType(index) == 2 -> SqlValue.Decimal(statement.getDouble(index))
                            statement.getColumnType(index) == 4 -> SqlValue.Bytes(statement.getBlob(index))
                            else -> SqlValue.Text(statement.getText(index))
                        }
                        values[statement.getColumnName(index)] = value
                    }
                    add(SqlRow(values))
                }
            }
        }

    override fun <T> transaction(block: () -> T): T {
        execute("BEGIN IMMEDIATE")
        return try {
            val result = block()
            execute("COMMIT")
            result
        } catch (failure: Throwable) {
            runCatching { execute("ROLLBACK") }
            throw failure
        }
    }

    override fun cipherVersion(): String = "IN-MEMORY TEST DATABASE ONLY"
    override fun close() = connection.close()

    private fun bind(statement: SQLiteStatement, arguments: List<SqlValue>) {
        arguments.forEachIndexed { offset, argument ->
            val index = offset + 1
            when (argument) {
                is SqlValue.Text -> statement.bindText(index, argument.value)
                is SqlValue.Number -> statement.bindLong(index, argument.value)
                is SqlValue.Decimal -> statement.bindDouble(index, argument.value)
                is SqlValue.Bytes -> statement.bindBlob(index, argument.value)
                SqlValue.Null -> statement.bindNull(index)
            }
        }
    }
}
