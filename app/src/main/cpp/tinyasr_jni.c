#define _GNU_SOURCE
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sched.h>

#include "tinyasr.h"
#include "tinylid.h"

static int pin_to_big_cores(void) {
    int cap[64] = {0}, n = 0, max = 0, big = 0;
    for (; n < 64; n++) {
        char path[96];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

static uint8_t *read_entire_file(const char *path, size_t *out_len) {
    *out_len = 0;
    if (path == NULL || path[0] == '\0') return NULL;
    FILE *f = fopen(path, "rb");
    if (f == NULL) return NULL;
    fseek(f, 0, SEEK_END);
    long sz = ftell(f);
    if (sz <= 0) {
        fclose(f);
        return NULL;
    }
    fseek(f, 0, SEEK_SET);
    uint8_t *buf = (uint8_t *)malloc((size_t)sz);
    if (buf == NULL) {
        fclose(f);
        return NULL;
    }
    size_t read_n = fread(buf, 1, (size_t)sz, f);
    fclose(f);
    if (read_n != (size_t)sz) {
        free(buf);
        return NULL;
    }
    *out_len = read_n;
    return buf;
}

typedef struct {
    char *data;
    size_t len;
    size_t cap;
} StrBuf;

static void sb_init(StrBuf *sb) {
    sb->cap = 1024;
    sb->len = 0;
    sb->data = (char *)malloc(sb->cap);
    if (sb->data != NULL) sb->data[0] = '\0';
}

static int sb_reserve(StrBuf *sb, size_t extra) {
    if (sb->data == NULL) return 0;
    if (sb->len + extra + 1 <= sb->cap) return 1;
    size_t new_cap = sb->cap * 2;
    while (new_cap < sb->len + extra + 1) new_cap *= 2;
    char *next = (char *)realloc(sb->data, new_cap);
    if (next == NULL) return 0;
    sb->data = next;
    sb->cap = new_cap;
    return 1;
}

static void sb_append_char(StrBuf *sb, char c) {
    if (!sb_reserve(sb, 1)) return;
    sb->data[sb->len++] = c;
    sb->data[sb->len] = '\0';
}

/* Appends inner items of a JSON array "[...]" into a combined JSON array buffer. */
static void sb_append_json_array_items(StrBuf *sb, const char *json, int *first_item) {
    if (json == NULL) return;
    while (*json == ' ' || *json == '\n' || *json == '\r' || *json == '\t') json++;
    if (*json != '[') return;
    json++;
    while (*json == ' ' || *json == '\n' || *json == '\r' || *json == '\t') json++;
    const char *end = strrchr(json, ']');
    if (end == NULL || end <= json) return;
    while (end > json && (*(end - 1) == ' ' || *(end - 1) == '\n' || *(end - 1) == '\r' || *(end - 1) == '\t')) {
        end--;
    }
    if (end <= json) return;
    size_t chunk_len = (size_t)(end - json);
    if (!*first_item) sb_append_char(sb, ',');
    if (sb_reserve(sb, chunk_len)) {
        memcpy(sb->data + sb->len, json, chunk_len);
        sb->len += chunk_len;
        sb->data[sb->len] = '\0';
        *first_item = 0;
    }
}

static void sb_free(StrBuf *sb) {
    free(sb->data);
    sb->data = NULL;
    sb->len = 0;
    sb->cap = 0;
}

JNIEXPORT jint JNICALL
Java_com_example_data_offline_TinyAsrNative_nativeVersion(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return (jint)tinyasr_version();
}

JNIEXPORT jlong JNICALL
Java_com_example_data_offline_TinyAsrNative_nativeLoadModel(
    JNIEnv *env,
    jobject thiz,
    jstring asr_path_j,
    jstring vad_path_j,
    jstring para_path_j
) {
    (void)thiz;
    if (asr_path_j == NULL || vad_path_j == NULL) return 0L;

    const char *asr_path = (*env)->GetStringUTFChars(env, asr_path_j, NULL);
    const char *vad_path = (*env)->GetStringUTFChars(env, vad_path_j, NULL);
    char err[512] = {0};

    tinyasr_models *m = tinyasr_load_file(asr_path, vad_path, err, sizeof err);

    (*env)->ReleaseStringUTFChars(env, asr_path_j, asr_path);
    (*env)->ReleaseStringUTFChars(env, vad_path_j, vad_path);

    if (m == NULL) return 0L;

    if (para_path_j != NULL) {
        const char *para_path = (*env)->GetStringUTFChars(env, para_path_j, NULL);
        if (para_path != NULL && para_path[0] != '\0') {
            char perr[256] = {0};
            tinyasr_set_para_file(m, para_path, perr, sizeof perr);
        }
        (*env)->ReleaseStringUTFChars(env, para_path_j, para_path);
    }

    int big = pin_to_big_cores();
    tinyasr_set_threads(m, (uint32_t)(big > 0 ? big : 1));
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_com_example_data_offline_TinyAsrNative_nativeFreeModel(JNIEnv *env, jobject thiz, jlong handle) {
    (void)env;
    (void)thiz;
    if (handle == 0L) return;
    tinyasr_models *m = (tinyasr_models *)(intptr_t)handle;
    tinyasr_free(m);
}

JNIEXPORT jstring JNICALL
Java_com_example_data_offline_TinyAsrNative_nativeTranscribeFile(
    JNIEnv *env,
    jobject thiz,
    jlong handle,
    jfloatArray pcm_j,
    jstring lang_j,
    jint beam_j
) {
    (void)thiz;
    if (handle == 0L || pcm_j == NULL || lang_j == NULL) {
        return (*env)->NewStringUTF(env, "ERROR: Invalid arguments");
    }

    tinyasr_models *m = (tinyasr_models *)(intptr_t)handle;
    const char *lang = (*env)->GetStringUTFChars(env, lang_j, NULL);
    char err[512] = {0};
    tinyasr_file *f = tinyasr_file_new(m, lang, (uint32_t)(beam_j > 0 ? beam_j : 0), err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang_j, lang);

    if (f == NULL) {
        char msg[560];
        snprintf(msg, sizeof msg, "ERROR: %s", err[0] ? err : "Could not create recognition session");
        return (*env)->NewStringUTF(env, msg);
    }

    jsize n = (*env)->GetArrayLength(env, pcm_j);
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcm_j, NULL);
    if (pcm == NULL) {
        tinyasr_file_free(f);
        return (*env)->NewStringUTF(env, "ERROR: Could not read PCM samples");
    }

    StrBuf out;
    sb_init(&out);
    sb_append_char(&out, '[');
    int first_item = 1;

    const size_t chunk = 16000 * 4; /* 4s chunks */
    for (size_t off = 0; off < (size_t)n; off += chunk) {
        size_t take = ((size_t)n - off < chunk) ? ((size_t)n - off) : chunk;
        tinyasr_file_push(f, pcm + off, take);
        const char *piece;
        while ((piece = tinyasr_file_next(f)) != NULL) {
            sb_append_json_array_items(&out, piece, &first_item);
        }
    }

    tinyasr_file_finish(f);
    const char *piece;
    while ((piece = tinyasr_file_next(f)) != NULL) {
        sb_append_json_array_items(&out, piece, &first_item);
    }

    sb_append_char(&out, ']');
    (*env)->ReleaseFloatArrayElements(env, pcm_j, pcm, JNI_ABORT);
    tinyasr_file_free(f);

    jstring result = (*env)->NewStringUTF(env, out.data != NULL ? out.data : "[]");
    sb_free(&out);
    return result;
}

JNIEXPORT jstring JNICALL
Java_com_example_data_offline_TinyAsrNative_nativeDetectLanguage(
    JNIEnv *env,
    jobject thiz,
    jstring lid_path_j,
    jstring vad_path_j,
    jfloatArray pcm_j,
    jstring candidates_j
) {
    (void)thiz;
    if (lid_path_j == NULL || pcm_j == NULL) {
        return (*env)->NewStringUTF(env, "");
    }

    const char *lid_path = (*env)->GetStringUTFChars(env, lid_path_j, NULL);
    size_t lid_len = 0;
    uint8_t *lid_buf = read_entire_file(lid_path, &lid_len);
    (*env)->ReleaseStringUTFChars(env, lid_path_j, lid_path);

    if (lid_buf == NULL) {
        return (*env)->NewStringUTF(env, "");
    }

    TinylidModel *lid = tinylid_load(lid_buf, lid_len);
    free(lid_buf);
    if (lid == NULL) {
        return (*env)->NewStringUTF(env, "");
    }

    if (vad_path_j != NULL) {
        const char *vad_path = (*env)->GetStringUTFChars(env, vad_path_j, NULL);
        size_t vad_len = 0;
        uint8_t *vad_buf = read_entire_file(vad_path, &vad_len);
        (*env)->ReleaseStringUTFChars(env, vad_path_j, vad_path);
        if (vad_buf != NULL) {
            tinylid_set_vad(lid, vad_buf, vad_len);
            free(vad_buf);
        }
    }

    int big = pin_to_big_cores();
    tinylid_set_threads(lid, (uint32_t)(big > 0 ? big : 1));

    jsize n = (*env)->GetArrayLength(env, pcm_j);
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcm_j, NULL);
    const char *candidates = candidates_j != NULL ? (*env)->GetStringUTFChars(env, candidates_j, NULL) : "";

    char detected[32] = {0};
    float prob = 0.0f;
    if (pcm != NULL) {
        int32_t rc = tinylid_detect(lid, pcm, (size_t)n, candidates, detected, sizeof detected, &prob);
        if (rc != 1) detected[0] = '\0';
        (*env)->ReleaseFloatArrayElements(env, pcm_j, pcm, JNI_ABORT);
    }

    if (candidates_j != NULL) {
        (*env)->ReleaseStringUTFChars(env, candidates_j, candidates);
    }
    tinylid_free(lid);
    return (*env)->NewStringUTF(env, detected);
}
