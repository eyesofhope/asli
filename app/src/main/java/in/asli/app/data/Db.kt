package `in`.asli.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One row per barcode: the cached product (Open Food Facts JSON shape) and when the user last looked at it. */
@Entity(tableName = "products")
data class ProductRow(
    @PrimaryKey val barcode: String,
    val json: String,
    val fetchedAt: Long,
    val viewedAt: Long,
    val fromUser: Boolean,
)

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE barcode = :barcode")
    suspend fun get(barcode: String): ProductRow?

    @Upsert
    suspend fun put(row: ProductRow)

    @Query("SELECT * FROM products WHERE viewedAt > 0 ORDER BY viewedAt DESC LIMIT 200")
    fun history(): Flow<List<ProductRow>>

    @Query("DELETE FROM products WHERE barcode = :barcode")
    suspend fun delete(barcode: String)

    @Query("UPDATE products SET viewedAt = 0")
    suspend fun clearHistory()
}

@Database(entities = [ProductRow::class], version = 1, exportSchema = false)
abstract class AsliDatabase : RoomDatabase() {
    abstract fun products(): ProductDao

    companion object {
        fun open(context: Context) = Room.databaseBuilder(context, AsliDatabase::class.java, "asli.db").build()
    }
}
