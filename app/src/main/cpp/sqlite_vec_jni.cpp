// OmniRead native vector index: SQLite amalgamation + sqlite-vec (vendored
// donors) behind JNI.
#include "sqlite-vec.h"
#include <cstdint>
#include <cstring>
#include <jni.h>
#include <sqlite3.h>
#include <string>
#include <vector>

namespace {

struct VecDb {
  sqlite3 *db = nullptr;
};

std::string jstringToString(JNIEnv *env, jstring s) {
  if (s == nullptr)
    return std::string();
  const char *chars = env->GetStringUTFChars(s, nullptr);
  std::string out(chars ? chars : "");
  if (chars)
    env->ReleaseStringUTFChars(s, chars);
  return out;
}

bool execSql(sqlite3 *db, const std::string &sql,
             std::string *errOut = nullptr) {
  char *err = nullptr;
  int rc = sqlite3_exec(db, sql.c_str(), nullptr, nullptr, &err);
  if (rc != SQLITE_OK) {
    if (errOut)
      *errOut = err ? err : "sqlite error";
    if (err)
      sqlite3_free(err);
    return false;
  }
  return true;
}

int countRows(sqlite3 *db) {
  sqlite3_stmt *st = nullptr;
  int total = 0;
  if (sqlite3_prepare_v2(db, "SELECT count(*) FROM vec_items", -1, &st,
                         nullptr) == SQLITE_OK) {
    if (sqlite3_step(st) == SQLITE_ROW)
      total = sqlite3_column_int(st, 0);
    sqlite3_finalize(st);
  }
  return total;
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_omniread_app_nativebridge_NativeVecBridge_sqliteVersion(JNIEnv *env,
                                                                 jobject) {
  return env->NewStringUTF(sqlite3_libversion());
}

JNIEXPORT jstring JNICALL
Java_com_omniread_app_nativebridge_NativeVecBridge_vecVersion(JNIEnv *env,
                                                              jobject) {
  return env->NewStringUTF(SQLITE_VEC_VERSION);
}

JNIEXPORT jlong JNICALL Java_com_omniread_app_nativebridge_NativeVecBridge_open(
    JNIEnv *env, jobject, jstring path, jint dims) {
  if (dims <= 0 || dims > 4096)
    return 0;
  std::string p = jstringToString(env, path);
  sqlite3 *db = nullptr;
  if (sqlite3_open(p.c_str(), &db) != SQLITE_OK) {
    if (db)
      sqlite3_close(db);
    return 0;
  }
  sqlite3_busy_timeout(db, 3000);
  if (sqlite3_vec_init(db, nullptr, nullptr) != SQLITE_OK) {
    sqlite3_close(db);
    return 0;
  }
  std::string sql = "CREATE VIRTUAL TABLE IF NOT EXISTS vec_items USING "
                    "vec0(embedding float[" +
                    std::to_string(dims) + "])";
  if (!execSql(db, sql)) {
    sqlite3_close(db);
    return 0;
  }
  auto *holder = new VecDb();
  holder->db = db;
  return reinterpret_cast<jlong>(holder);
}

JNIEXPORT jboolean JNICALL
Java_com_omniread_app_nativebridge_NativeVecBridge_put(JNIEnv *env, jobject,
                                                       jlong handle, jint id,
                                                       jfloatArray vector) {
  auto *holder = reinterpret_cast<VecDb *>(handle);
  if (holder == nullptr || holder->db == nullptr || vector == nullptr)
    return JNI_FALSE;
  jsize n = env->GetArrayLength(vector);
  if (n <= 0)
    return JNI_FALSE;
  std::vector<float> data(static_cast<size_t>(n));
  env->GetFloatArrayRegion(vector, 0, n, data.data());
  // vec0 does not support INSERT OR REPLACE: delete then insert.
  {
    sqlite3_stmt *del = nullptr;
    if (sqlite3_prepare_v2(holder->db, "DELETE FROM vec_items WHERE rowid = ?",
                           -1, &del, nullptr) == SQLITE_OK) {
      sqlite3_bind_int64(del, 1, id);
      sqlite3_step(del);
      sqlite3_finalize(del);
    }
  }
  sqlite3_stmt *st = nullptr;
  if (sqlite3_prepare_v2(
          holder->db, "INSERT INTO vec_items(rowid, embedding) VALUES (?, ?)",
          -1, &st, nullptr) != SQLITE_OK) {
    return JNI_FALSE;
  }
  sqlite3_bind_int64(st, 1, id);
  sqlite3_bind_blob(st, 2, data.data(),
                    static_cast<int>(data.size() * sizeof(float)),
                    SQLITE_TRANSIENT);
  int rc = sqlite3_step(st);
  sqlite3_finalize(st);
  return rc == SQLITE_DONE ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloatArray JNICALL
Java_com_omniread_app_nativebridge_NativeVecBridge_search(JNIEnv *env, jobject,
                                                          jlong handle,
                                                          jfloatArray vector,
                                                          jint k) {
  auto *holder = reinterpret_cast<VecDb *>(handle);
  if (holder == nullptr || holder->db == nullptr || vector == nullptr ||
      k <= 0) {
    return env->NewFloatArray(0);
  }
  jsize n = env->GetArrayLength(vector);
  std::vector<float> q(static_cast<size_t>(n));
  env->GetFloatArrayRegion(vector, 0, n, q.data());
  std::vector<float> out;
  sqlite3_stmt *st = nullptr;
  if (sqlite3_prepare_v2(holder->db,
                         "SELECT rowid, distance FROM vec_items WHERE "
                         "embedding MATCH ? AND k = ? ORDER BY distance",
                         -1, &st, nullptr) == SQLITE_OK) {
    sqlite3_bind_blob(st, 1, q.data(),
                      static_cast<int>(q.size() * sizeof(float)),
                      SQLITE_TRANSIENT);
    sqlite3_bind_int(st, 2, k);
    while (sqlite3_step(st) == SQLITE_ROW) {
      out.push_back(static_cast<float>(sqlite3_column_int64(st, 0)));
      out.push_back(static_cast<float>(sqlite3_column_double(st, 1)));
    }
    sqlite3_finalize(st);
  }
  jfloatArray arr = env->NewFloatArray(static_cast<jsize>(out.size()));
  if (arr != nullptr && !out.empty())
    env->SetFloatArrayRegion(arr, 0, static_cast<jsize>(out.size()),
                             out.data());
  return arr;
}

JNIEXPORT jint JNICALL Java_com_omniread_app_nativebridge_NativeVecBridge_count(
    JNIEnv *, jobject, jlong handle) {
  auto *holder = reinterpret_cast<VecDb *>(handle);
  if (holder == nullptr || holder->db == nullptr)
    return 0;
  return countRows(holder->db);
}

JNIEXPORT jboolean JNICALL
Java_com_omniread_app_nativebridge_NativeVecBridge_remove(JNIEnv *, jobject,
                                                          jlong handle,
                                                          jint id) {
  auto *holder = reinterpret_cast<VecDb *>(handle);
  if (holder == nullptr || holder->db == nullptr)
    return JNI_FALSE;
  sqlite3_stmt *st = nullptr;
  if (sqlite3_prepare_v2(holder->db, "DELETE FROM vec_items WHERE rowid = ?",
                         -1, &st, nullptr) != SQLITE_OK)
    return JNI_FALSE;
  sqlite3_bind_int64(st, 1, id);
  int rc = sqlite3_step(st);
  sqlite3_finalize(st);
  return rc == SQLITE_DONE ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_com_omniread_app_nativebridge_NativeVecBridge_close(
    JNIEnv *, jobject, jlong handle) {
  auto *holder = reinterpret_cast<VecDb *>(handle);
  if (holder == nullptr)
    return;
  if (holder->db)
    sqlite3_close(holder->db);
  delete holder;
}

} // extern "C"
