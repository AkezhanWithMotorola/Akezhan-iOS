// What the engine shows to the outside. Plain C, so that Rust (or anybody) can call it.
// Times are milliseconds of a recording, sound is 32 bit float, two channels one after the other.
#pragma once
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif

typedef struct AkTape AkTape;     // the sound of one song, which may still be growing
typedef struct AkEngine AkEngine; // the bus: two decks, a voice above them, equalizer, limiter, speaker
typedef struct AkModel AkModel;   // mixingbyakezhan.json
typedef struct AkEdge AkEdge;     // what was heard at one end of a song

// --- tapes. One thread writes, others read.
AkTape* ak_tape_new(uint32_t rate, int wide);          // wide: more than 16 bit
AkTape* ak_tape_keep(AkTape*);
void ak_tape_free(AkTape*);
void ak_tape_push(AkTape*, const float* sound, uint32_t frames);
void ak_tape_finish(AkTape*);
int ak_tape_finished(const AkTape*);
double ak_tape_ms(const AkTape*);                      // where the tape ends now
double ak_tape_begins(const AkTape*);                  // where it begins: long recordings forget what is behind
void ak_tape_forget(AkTape*, double before_ms);
void ak_tape_restart(AkTape*, double at_ms);           // what is pushed next belongs there

// --- the bus
typedef struct {
    double start, overlap;  // where the mix begins in the ending song and how long it takes there
    double cue, enter;      // the place of the next song which is heard `enter` ms after the beginning
    double speed, beat;     // speed of the next song while both sound; length of a beat for the echo
    double match;           // how much louder the next song has to be at first
    int style;              // 0 plain fade, 1.. a style of the model
    int matched;            // whether the beats fall together
    float knobs[2][4][129]; // level, bass, sweep, echo of the ending song and of the next one over the mix
} AkPlan;

typedef struct {
    uint64_t song;          // the number which was given to the song that is heard
    double at;              // its place
    int playing, mixing, starving, ended, has_next, device;
    double mix;             // how far the mix is, 0 to 1
    double latency;         // how much later the speaker is
    float bass, loud;       // now, 0 to about 1
} AkStatus;

AkEngine* ak_engine_new(uint32_t rate, int speaker);   // rate 0: that of the device. speaker 0: only ak_render makes sound
void ak_engine_free(AkEngine*);
uint32_t ak_engine_rate(const AkEngine*);
void ak_load(AkEngine*, AkTape*, uint64_t song, double at, int play);
void ak_next(AkEngine*, AkTape* or_null, uint64_t song, double from); // follows without a gap
void ak_plan_set(AkEngine*, const AkPlan* or_null);
void ak_play(AkEngine*, int on);
void ak_seek(AkEngine*, double at);
void ak_volume(AkEngine*, float v, float seconds);
void ak_speed(AkEngine*, float v);
void ak_equalizer(AkEngine*, int on, const float* ten_gains_db, float bass_db);
void ak_say(AkEngine*, AkTape* or_null, float duck);   // a voice over the music, which gives way
int ak_saying(const AkEngine*);
void ak_status(AkEngine*, AkStatus*);
void ak_bars(AkEngine*, float* bars, int count);       // the spectrum of what is heard
void ak_render(AkEngine*, float* sound, uint32_t frames);
int ak_devices(AkEngine*, char* names, int size);      // one name in a line, the usual one first
void ak_device(AkEngine*, const char* name_or_null);

// --- ears
// Gets 1500 x 128 numbers and answers with 1500 beats, 1500 first beats, 187 voices, 48 numbers of style, 3 of mood. 0: it cannot.
typedef int (*AkInfer)(void* user, const float* sheet, float* beat, float* down, float* voice, float* style, float* mood);

typedef struct { double bpm; int tonic, minor; double sure; int heard; float style[48], mood[3]; } AkTone; // bpm 0, tonic -1: not known

AkModel* ak_model_new(const char* json);
void ak_model_free(AkModel*);
double ak_model_fits(const AkModel*, double tempo, double next_tempo, double seconds, double next_seconds, double* beats);
AkEdge* ak_listen(const AkTape*, int ending, const AkModel* model_or_null, AkInfer infer_or_null, void* user);
void ak_edge_free(AkEdge*);
void ak_edge_about(const AkEdge*, double* bpm, double* bar, double* from, double* until, double* level, double* strong);
void ak_make_plan(const AkModel* model_or_null, const AkEdge* ending_or_null, const AkEdge* next_or_null, double length, double next_length, double after, AkPlan*);
int ak_tell_tone(const AkTape*, const AkModel*, AkInfer infer_or_null, void* user, AkTone*);
int ak_pick(const AkTone* now, const AkTone* songs, int count, const AkModel*); // which song should follow, -1: nobody knows
int ak_together(const AkTone*, const AkTone*);

#ifdef __cplusplus
}
#endif
