/* Pont vers sherpa-onnx : son interface Kotlin ne rend pas l'instant de chaque phrase, son interface C si. */
#include <jni.h>
#include <string.h>
#include "c-api.h"

JNIEXPORT jlong JNICALL Java_com_lyricpilote_app_listen_Engine_open(JNIEnv *env, jobject self, jstring encoder, jstring decoder, jstring tokens, jint threads) {
    const char *e = (*env)->GetStringUTFChars(env, encoder, 0);
    const char *d = (*env)->GetStringUTFChars(env, decoder, 0);
    const char *t = (*env)->GetStringUTFChars(env, tokens, 0);
    SherpaOnnxOfflineRecognizerConfig c;
    memset(&c, 0, sizeof c);
    c.feat_config.sample_rate = 16000;
    c.feat_config.feature_dim = 80;
    c.model_config.whisper.encoder = e;
    c.model_config.whisper.decoder = d;
    c.model_config.whisper.language = "";
    c.model_config.whisper.task = "transcribe";
    c.model_config.whisper.tail_paddings = -1;
    c.model_config.whisper.enable_segment_timestamps = 1;
    c.model_config.tokens = t;
    c.model_config.num_threads = threads;
    c.model_config.provider = "cpu";
    c.decoding_method = "greedy_search";
    const SherpaOnnxOfflineRecognizer *r = SherpaOnnxCreateOfflineRecognizer(&c);
    (*env)->ReleaseStringUTFChars(env, encoder, e);
    (*env)->ReleaseStringUTFChars(env, decoder, d);
    (*env)->ReleaseStringUTFChars(env, tokens, t);
    return (jlong) (intptr_t) r;
}

/* Le résultat part en octets : le texte peut contenir des caractères que NewStringUTF refuse. */
JNIEXPORT jbyteArray JNICALL Java_com_lyricpilote_app_listen_Engine_hear(JNIEnv *env, jobject self, jlong handle, jfloatArray samples, jint count, jint rate) {
    const SherpaOnnxOfflineRecognizer *r = (const SherpaOnnxOfflineRecognizer *) (intptr_t) handle;
    const SherpaOnnxOfflineStream *s = SherpaOnnxCreateOfflineStream(r);
    jfloat *p = (*env)->GetFloatArrayElements(env, samples, 0);
    SherpaOnnxAcceptWaveformOffline(s, rate, p, count);
    (*env)->ReleaseFloatArrayElements(env, samples, p, JNI_ABORT);
    SherpaOnnxDecodeOfflineStream(r, s);
    const char *json = SherpaOnnxGetOfflineStreamResultAsJson(s);
    jbyteArray out = 0;
    if (json) {
        jsize n = (jsize) strlen(json);
        out = (*env)->NewByteArray(env, n);
        if (out) (*env)->SetByteArrayRegion(env, out, 0, n, (const jbyte *) json);
        SherpaOnnxDestroyOfflineStreamResultJson(json);
    }
    SherpaOnnxDestroyOfflineStream(s);
    return out;
}

JNIEXPORT void JNICALL Java_com_lyricpilote_app_listen_Engine_close(JNIEnv *env, jobject self, jlong handle) {
    SherpaOnnxDestroyOfflineRecognizer((const SherpaOnnxOfflineRecognizer *) (intptr_t) handle);
}
