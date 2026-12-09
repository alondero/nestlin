
#include "ra_facade.h"

#define RC_CLIENT_SUPPORTS_HASH 1

#include <rc_client.h>
#include <rc_api_request.h>
#include <rc_hash.h>
#include <rc_consoles.h>
#include <rc_compat.h>

#include <stddef.h>
#include <string.h>
#include <stdlib.h>
#include <stdio.h>

#if defined(_WIN32)
#  include <windows.h>
#else
#  include <time.h>
#  include <pthread.h>
#endif

#if defined(_WIN32)
typedef CRITICAL_SECTION facade_lock_t;
static void facade_lock_init(facade_lock_t* l)    { InitializeCriticalSection(l); }
static void facade_lock_destroy(facade_lock_t* l) { DeleteCriticalSection(l); }
static void facade_lock(facade_lock_t* l)         { EnterCriticalSection(l); }
static void facade_unlock(facade_lock_t* l)       { LeaveCriticalSection(l); }
#else
typedef pthread_mutex_t facade_lock_t;
static void facade_lock_init(facade_lock_t* l)    { pthread_mutex_init(l, NULL); }
static void facade_lock_destroy(facade_lock_t* l) { pthread_mutex_destroy(l); }
static void facade_lock(facade_lock_t* l)         { pthread_mutex_lock(l); }
static void facade_unlock(facade_lock_t* l)       { pthread_mutex_unlock(l); }
#endif

#if defined(_WIN32)
static SRWLOCK g_live_lock = SRWLOCK_INIT;
static void live_lock(void)   { AcquireSRWLockExclusive(&g_live_lock); }
static void live_unlock(void) { ReleaseSRWLockExclusive(&g_live_lock); }
#else
static pthread_mutex_t g_live_lock = PTHREAD_MUTEX_INITIALIZER;
static void live_lock(void)   { pthread_mutex_lock(&g_live_lock); }
static void live_unlock(void) { pthread_mutex_unlock(&g_live_lock); }
#endif

static void facade_sleep_ms(int ms) {
    if (ms <= 0) return;
#if defined(_WIN32)
    Sleep((DWORD)ms);
#else
    struct timespec ts;
    ts.tv_sec = ms / 1000;
    ts.tv_nsec = (long)(ms % 1000) * 1000000L;
    while (nanosleep(&ts, &ts) == -1) {
        if (ts.tv_sec == 0 && ts.tv_nsec == 0) break;
    }
#endif
}


#define RA_FACADE_VERSION_STRING  "1.1.0"


#define RA_FACADE_EVENT_QUEUE_CAP 64

typedef struct ra_facade_event_queue_s {
    ra_event_t  slots[RA_FACADE_EVENT_QUEUE_CAP];
    int32_t     head;
    int32_t     tail;
    int32_t     count;
} ra_facade_event_queue_t;

static void event_queue_init(ra_facade_event_queue_t* q) {
    memset(q, 0, sizeof(*q));
}

static void event_queue_clear(ra_facade_event_queue_t* q) {
    q->head = 0;
    q->tail = 0;
    q->count = 0;
}

static int event_queue_push(ra_facade_event_queue_t* q, const ra_event_t* src) {
    if (q->count >= RA_FACADE_EVENT_QUEUE_CAP) {
        q->head = (q->head + 1) % RA_FACADE_EVENT_QUEUE_CAP;
        q->count--;
    }
    q->slots[q->tail] = *src;
    q->tail = (q->tail + 1) % RA_FACADE_EVENT_QUEUE_CAP;
    q->count++;
    return 1;
}

static int event_queue_pop(ra_facade_event_queue_t* q, ra_event_t* dst) {
    if (q->count == 0) return 0;
    *dst = q->slots[q->head];
    q->head = (q->head + 1) % RA_FACADE_EVENT_QUEUE_CAP;
    q->count--;
    return 1;
}


#define RA_FACADE_HTTP_QUEUE_CAP 16

typedef struct ra_http_slot_s {
    int32_t              used;
    int32_t              dispatched;
    uint32_t             request_id;
    char*                url;
    char*                post_data;
    char*                content_type;
    rc_client_server_callback_t callback;
    void*                callback_data;
} ra_http_slot_t;

typedef struct ra_facade_http_queue_s {
    ra_http_slot_t  slots[RA_FACADE_HTTP_QUEUE_CAP];
    uint32_t        next_request_id;
} ra_facade_http_queue_t;

static char* facade_strdup(const char* s) {
    if (s == NULL) return NULL;
    size_t n = strlen(s) + 1;
    char* copy = (char*)malloc(n);
    if (copy != NULL) memcpy(copy, s, n);
    return copy;
}

static void http_slot_release(ra_http_slot_t* slot) {
    if (slot->post_data != NULL) memset(slot->post_data, 0, strlen(slot->post_data));
    free(slot->url);
    free(slot->post_data);
    free(slot->content_type);
    memset(slot, 0, sizeof(*slot));
}

static void http_queue_init(ra_facade_http_queue_t* q) {
    memset(q, 0, sizeof(*q));
    q->next_request_id = 1;
}

static int http_queue_push(ra_facade_http_queue_t* q,
                           const rc_api_request_t* request,
                           rc_client_server_callback_t callback,
                           void* callback_data) {
    ra_http_slot_t* slot = NULL;
    for (int32_t i = 0; i < RA_FACADE_HTTP_QUEUE_CAP; ++i) {
        if (!q->slots[i].used) { slot = &q->slots[i]; break; }
    }
    if (slot == NULL) return 0;

    slot->url = facade_strdup(request->url);
    slot->post_data = facade_strdup(request->post_data);
    slot->content_type = facade_strdup(request->content_type);
    if (slot->url == NULL ||
        (request->post_data != NULL && slot->post_data == NULL) ||
        (request->content_type != NULL && slot->content_type == NULL)) {
        http_slot_release(slot);
        return 0;
    }
    slot->used = 1;
    slot->dispatched = 0;
    slot->request_id = q->next_request_id++;
    if (q->next_request_id == 0) q->next_request_id = 1;
    slot->callback = callback;
    slot->callback_data = callback_data;
    return 1;
}

static ra_http_slot_t* http_queue_next_undispatched(ra_facade_http_queue_t* q) {
    ra_http_slot_t* oldest = NULL;
    for (int32_t i = 0; i < RA_FACADE_HTTP_QUEUE_CAP; ++i) {
        ra_http_slot_t* s = &q->slots[i];
        if (!s->used || s->dispatched) continue;
        if (oldest == NULL || (int32_t)(s->request_id - oldest->request_id) < 0) oldest = s;
    }
    return oldest;
}

static int http_queue_take(ra_facade_http_queue_t* q,
                           uint32_t request_id,
                           rc_client_server_callback_t* out_callback,
                           void** out_callback_data) {
    for (int32_t i = 0; i < RA_FACADE_HTTP_QUEUE_CAP; ++i) {
        ra_http_slot_t* s = &q->slots[i];
        if (!s->used || s->request_id != request_id) continue;
        *out_callback = s->callback;
        *out_callback_data = s->callback_data;
        http_slot_release(s);
        return 1;
    }
    return 0;
}

static int http_queue_take_any(ra_facade_http_queue_t* q,
                               rc_client_server_callback_t* out_callback,
                               void** out_callback_data) {
    for (int32_t i = 0; i < RA_FACADE_HTTP_QUEUE_CAP; ++i) {
        if (q->slots[i].used) {
            return http_queue_take(q, q->slots[i].request_id, out_callback, out_callback_data);
        }
    }
    return 0;
}

static void invoke_server_callback(rc_client_server_callback_t callback,
                                   void* callback_data,
                                   int32_t status,
                                   const char* body,
                                   size_t body_length) {
    rc_api_server_response_t response;
    memset(&response, 0, sizeof(response));
    response.http_status_code = status;
    response.body = body;
    response.body_length = body_length;
    if (callback != NULL) callback(&response, callback_data);
}


struct ra_facade_s {
    rc_client_t*              client;

    ra_facade_read_memory_fn  read_fn;
    void*                     read_userdata;

    ra_facade_event_queue_t   events;

    uint32_t                  generation;

    facade_lock_t             lock;

    ra_facade_http_queue_t    http;

    int32_t                   login_in_flight;

    int32_t                   login_outcome;
    int32_t                   login_result;
    char                      login_error[RA_FACADE_ERROR_MAX];

    rc_client_achievement_list_t* achievement_list;

    int32_t                   hardcore_enabled_snapshot;
    int32_t                   load_state_snapshot;

    struct ra_facade_s*       next_live;
};

typedef struct ra_facade_s ra_facade_t;

static ra_facade_t* g_live_handles = NULL;

static void live_register(ra_facade_t* facade) {
    live_lock();
    facade->next_live = g_live_handles;
    g_live_handles = facade;
    live_unlock();
}

static int live_unregister(const void* facade) {
    int found = 0;
    live_lock();
    for (ra_facade_t** link = &g_live_handles; *link != NULL; link = &(*link)->next_live) {
        if (*link == facade) {
            *link = (*link)->next_live;
            found = 1;
            break;
        }
    }
    live_unlock();
    return found;
}


static void copy_truncated(char* dst, size_t dst_capacity, const char* src) {
    if (dst_capacity == 0) return;
    if (src == NULL) { dst[0] = '\0'; return; }
    size_t i;
    for (i = 0; i + 1 < dst_capacity && src[i] != '\0'; ++i) {
        dst[i] = src[i];
    }
    dst[i] = '\0';
}

static void handle_event(const rc_client_event_t* event, rc_client_t* client) {
    ra_facade_t* facade = (ra_facade_t*)rc_client_get_userdata(client);
    if (facade == NULL) return;

    ra_event_t out;
    memset(&out, 0, sizeof(out));
    out.type = (int32_t)event->type;

    switch (event->type) {
        case RC_CLIENT_EVENT_ACHIEVEMENT_TRIGGERED:
        case RC_CLIENT_EVENT_GAME_COMPLETED:
        case RC_CLIENT_EVENT_SUBSET_COMPLETED:
        case RC_CLIENT_EVENT_ACHIEVEMENT_CHALLENGE_INDICATOR_SHOW:
        case RC_CLIENT_EVENT_ACHIEVEMENT_CHALLENGE_INDICATOR_HIDE:
        case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_SHOW:
        case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_HIDE:
        case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_UPDATE:
            if (event->achievement != NULL) {
                out.achievement_id = event->achievement->id;
                out.achievement_points = event->achievement->points;
                copy_truncated(out.achievement_title,
                               sizeof(out.achievement_title),
                               event->achievement->title);
                copy_truncated(out.achievement_description,
                               sizeof(out.achievement_description),
                               event->achievement->description);
                copy_truncated(out.achievement_badge,
                               sizeof(out.achievement_badge),
                               event->achievement->badge_name);
                out.measured_percent = event->achievement->measured_percent;
            }
            break;

        case RC_CLIENT_EVENT_LEADERBOARD_STARTED:
        case RC_CLIENT_EVENT_LEADERBOARD_FAILED:
        case RC_CLIENT_EVENT_LEADERBOARD_SUBMITTED:
        case RC_CLIENT_EVENT_LEADERBOARD_SCOREBOARD:
            if (event->leaderboard != NULL) {
                out.leaderboard_id = event->leaderboard->id;
                out.leaderboard_format = (int32_t)event->leaderboard->format;
                out.leaderboard_lower_is_better =
                    (int32_t)event->leaderboard->lower_is_better;
            }
            break;

        case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_SHOW:
        case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_HIDE:
        case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_UPDATE:
            if (event->leaderboard_tracker != NULL) {
                out.leaderboard_id = event->leaderboard_tracker->id;
                copy_truncated(out.leaderboard_tracker,
                               sizeof(out.leaderboard_tracker),
                               event->leaderboard_tracker->display);
            }
            break;

        case RC_CLIENT_EVENT_SERVER_ERROR:
            if (event->server_error != NULL) {
                out.server_result_code = event->server_error->result;
                out.server_related_id = event->server_error->related_id;
                copy_truncated(out.server_error_message,
                               sizeof(out.server_error_message),
                               event->server_error->error_message);
                copy_truncated(out.server_api_path,
                               sizeof(out.server_api_path),
                               event->server_error->api);
            }
            break;

        case RC_CLIENT_EVENT_RESET:
        case RC_CLIENT_EVENT_DISCONNECTED:
        case RC_CLIENT_EVENT_RECONNECTED:
        default:
            break;
    }

    facade_lock(&facade->lock);
    event_queue_push(&facade->events, &out);
    facade_unlock(&facade->lock);
}


static void login_completion_callback(int result,
                                      const char* error_message,
                                      rc_client_t* client,
                                      void* callback_userdata) {
    (void)client;
    ra_facade_t* facade = (ra_facade_t*)callback_userdata;
    if (facade == NULL) return;
    facade_lock(&facade->lock);
    facade->login_in_flight = 0;
    facade->login_outcome = (result == RC_OK) ? RA_LOGIN_OUTCOME_SUCCEEDED
                                              : RA_LOGIN_OUTCOME_FAILED;
    facade->login_result = (int32_t)result;
    copy_truncated(facade->login_error, sizeof(facade->login_error),
                   result == RC_OK ? NULL : error_message);
    facade_unlock(&facade->lock);
}


static void server_call_shim(const rc_api_request_t* request,
                             rc_client_server_callback_t callback,
                             void* callback_data,
                             rc_client_t* client) {
    ra_facade_t* facade = (ra_facade_t*)rc_client_get_userdata(client);
    int queued = 0;
    if (facade != NULL && request != NULL && request->url != NULL &&
        strlen(request->url) < RA_FACADE_HTTP_URL_MAX &&
        (request->post_data == NULL || strlen(request->post_data) < RA_FACADE_HTTP_BODY_MAX) &&
        (request->content_type == NULL || strlen(request->content_type) < RA_FACADE_HTTP_CONTENT_TYPE_MAX)) {
        facade_lock(&facade->lock);
        queued = http_queue_push(&facade->http, request, callback, callback_data);
        facade_unlock(&facade->lock);
    }
    if (!queued) {
        invoke_server_callback(callback, callback_data,
                               RC_API_SERVER_RESPONSE_CLIENT_ERROR, NULL, 0);
    }
}


static uint32_t read_memory_shim(uint32_t address,
                                 uint8_t* buffer,
                                 uint32_t num_bytes,
                                 rc_client_t* client) {
    ra_facade_t* facade = (ra_facade_t*)rc_client_get_userdata(client);
    if (facade == NULL || facade->read_fn == NULL || buffer == NULL) {
        if (buffer != NULL && num_bytes > 0) memset(buffer, 0, num_bytes);
        return 0;
    }
    return facade->read_fn(address, buffer, num_bytes, facade->read_userdata);
}


RA_FACADE_EXPORT void* ra_facade_create(const char* server_url,
                                        const char* user_agent) {
    (void)server_url;
    (void)user_agent;
    ra_facade_t* facade = (ra_facade_t*)calloc(1, sizeof(ra_facade_t));
    if (facade == NULL) return NULL;

    facade_lock_init(&facade->lock);
    event_queue_init(&facade->events);
    http_queue_init(&facade->http);
    facade->generation = 1;
    facade->login_in_flight = 0;
    facade->login_outcome = RA_LOGIN_OUTCOME_NONE;
    facade->hardcore_enabled_snapshot = 0;
    facade->load_state_snapshot = (int32_t)RA_LOAD_STATE_IDLE;

    facade->client = rc_client_create(read_memory_shim, server_call_shim);
    if (facade->client == NULL) {
        facade_lock_destroy(&facade->lock);
        free(facade);
        return NULL;
    }
    rc_client_set_userdata(facade->client, facade);
    rc_client_set_event_handler(facade->client, handle_event);

    rc_client_set_hardcore_enabled(facade->client, 0);
    facade->hardcore_enabled_snapshot = rc_client_get_hardcore_enabled(facade->client);

    rc_client_set_spectator_mode_enabled(facade->client, 1);
    rc_client_set_unofficial_enabled(facade->client, 1);

    rc_client_set_allow_background_memory_reads(facade->client, 1);

    live_register(facade);
    return facade;
}

RA_FACADE_EXPORT int32_t ra_facade_destroy(void* handle) {
    if (handle == NULL) return (int32_t)RA_OK;
    if (!live_unregister(handle)) return (int32_t)RA_OK;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client != NULL) {
        rc_client_unload_game(facade->client);

        for (int pass = 0; pass < RA_FACADE_HTTP_QUEUE_CAP * 4; ++pass) {
            rc_client_server_callback_t cb = NULL;
            void* cb_data = NULL;
            facade_lock(&facade->lock);
            int taken = http_queue_take_any(&facade->http, &cb, &cb_data);
            facade_unlock(&facade->lock);
            if (!taken) break;
            invoke_server_callback(cb, cb_data, RC_API_SERVER_RESPONSE_CLIENT_ERROR, NULL, 0);
        }

        facade_lock(&facade->lock);
        event_queue_clear(&facade->events);
        facade_unlock(&facade->lock);
        if (facade->achievement_list != NULL) {
            rc_client_destroy_achievement_list(facade->achievement_list);
            facade->achievement_list = NULL;
        }
        facade->generation++;
        rc_client_destroy(facade->client);
        facade->client = NULL;

        for (int32_t i = 0; i < RA_FACADE_HTTP_QUEUE_CAP; ++i) {
            http_slot_release(&facade->http.slots[i]);
        }
        facade_lock_destroy(&facade->lock);
    }
    memset(facade, 0, sizeof(*facade));
    free(facade);
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_is_signed_in(void* handle) {
    if (handle == NULL) return 0;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return 0;
    return rc_client_get_user_info(facade->client) != NULL ? 1 : 0;
}

static int begin_login_attempt(ra_facade_t* facade) {
    int claimed = 0;
    facade_lock(&facade->lock);
    if (!facade->login_in_flight) {
        facade->login_in_flight = 1;
        facade->login_outcome = RA_LOGIN_OUTCOME_NONE;
        facade->login_result = 0;
        memset(facade->login_error, 0, sizeof(facade->login_error));
        claimed = 1;
    }
    facade_unlock(&facade->lock);
    return claimed;
}

RA_FACADE_EXPORT int32_t ra_facade_begin_login_with_password(void* handle,
                                                             const char* username,
                                                             const char* password) {
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    if (username == NULL || password == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_DESTROYED;
    if (!begin_login_attempt(facade)) return (int32_t)RA_ERR_LIBRARY_STATE;
    rc_client_begin_login_with_password(
        facade->client, username, password,
        login_completion_callback, facade);
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_begin_login_with_token(void* handle,
                                                          const char* username,
                                                          const char* token) {
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    if (username == NULL || token == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_DESTROYED;
    if (!begin_login_attempt(facade)) return (int32_t)RA_ERR_LIBRARY_STATE;
    rc_client_begin_login_with_token(
        facade->client, username, token,
        login_completion_callback, facade);
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT void ra_facade_logout(void* handle) {
    if (handle == NULL) return;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return;
    facade->generation++;
    rc_client_logout(facade->client);
}

RA_FACADE_EXPORT int32_t ra_facade_get_user_info(void* handle, ra_user_info_t* out) {
    if (handle == NULL || out == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_DESTROYED;
    const rc_client_user_t* user = rc_client_get_user_info(facade->client);
    if (user == NULL) return (int32_t)RA_ERR_NOT_SIGNED_IN;
    memset(out, 0, sizeof(*out));
    copy_truncated(out->username, sizeof(out->username), user->username);
    copy_truncated(out->display_name, sizeof(out->display_name), user->display_name);
    char url_buffer[RA_FACADE_AVATAR_URL_MAX];
    memset(url_buffer, 0, sizeof(url_buffer));
    if (rc_client_user_get_image_url(user, url_buffer, sizeof(url_buffer)) == RC_OK) {
        copy_truncated(out->avatar_url, sizeof(out->avatar_url), url_buffer);
    } else if (user->avatar_url != NULL) {
        copy_truncated(out->avatar_url, sizeof(out->avatar_url), user->avatar_url);
    }
    copy_truncated(out->token, sizeof(out->token), user->token);
    out->score = user->score;
    out->score_softcore = user->score_softcore;
    out->num_unread_messages = user->num_unread_messages;
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_dequeue_http_request(void* handle,
                                                        ra_http_request_t* out) {
    if (handle == NULL || out == NULL) return 0;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return 0;
    int32_t found = 0;
    facade_lock(&facade->lock);
    ra_http_slot_t* slot = http_queue_next_undispatched(&facade->http);
    if (slot != NULL) {
        memset(out, 0, sizeof(*out));
        out->request_id = slot->request_id;
        copy_truncated(out->url, sizeof(out->url), slot->url);
        if (slot->post_data != NULL) {
            copy_truncated(out->post_data, sizeof(out->post_data), slot->post_data);
            out->has_post_data = 1;
        }
        copy_truncated(out->content_type, sizeof(out->content_type), slot->content_type);
        slot->dispatched = 1;
        found = 1;
    }
    facade_unlock(&facade->lock);
    return found;
}

RA_FACADE_EXPORT int32_t ra_facade_complete_http_request(void* handle,
                                                          uint32_t request_id,
                                                          int32_t status,
                                                          const char* body,
                                                          int32_t body_length) {
    if (handle == NULL) return 0;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return 0;
    rc_client_server_callback_t cb = NULL;
    void* cb_data = NULL;
    facade_lock(&facade->lock);
    int taken = http_queue_take(&facade->http, request_id, &cb, &cb_data);
    facade_unlock(&facade->lock);
    if (!taken) return 0;
    invoke_server_callback(cb, cb_data, status,
                           body_length > 0 ? body : NULL,
                           (size_t)(body_length > 0 ? body_length : 0));
    return 1;
}

RA_FACADE_EXPORT int32_t ra_facade_take_login_result(void* handle,
                                                      int32_t* out_result,
                                                      char* out_message,
                                                      int32_t message_capacity) {
    if (handle == NULL) return RA_LOGIN_OUTCOME_NONE;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return RA_LOGIN_OUTCOME_NONE;
    facade_lock(&facade->lock);
    int32_t outcome = facade->login_outcome;
    if (out_result != NULL) *out_result = facade->login_result;
    if (out_message != NULL && message_capacity > 0) {
        copy_truncated(out_message, (size_t)message_capacity, facade->login_error);
    }
    facade->login_outcome = RA_LOGIN_OUTCOME_NONE;
    facade_unlock(&facade->lock);
    return outcome;
}


RA_FACADE_EXPORT int32_t ra_facade_prepare_game(void* handle,
                                                const uint8_t* rom_bytes,
                                                int32_t rom_len,
                                                const char* display_name) {
    (void)display_name;
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    ra_facade_t* facade = (ra_facade_t*)handle;

    if (rom_bytes == NULL || rom_len <= 0) return (int32_t)RA_ERR_INVALID_ARG;

    facade_lock(&facade->lock);
    event_queue_clear(&facade->events);
    facade_unlock(&facade->lock);
    if (facade->achievement_list != NULL) {
        rc_client_destroy_achievement_list(facade->achievement_list);
        facade->achievement_list = NULL;
    }
    facade->generation++;

    rc_client_unload_game(facade->client);

    rc_client_async_handle_t* async = rc_client_begin_identify_and_load_game(
        facade->client,
        RC_CONSOLE_NINTENDO,
        NULL,
        (const uint8_t*)rom_bytes,
        (size_t)rom_len,
        NULL,
        NULL);
    (void)async;

    facade->load_state_snapshot = (int32_t)ra_facade_get_load_state(handle);

    if (rc_client_get_user_info(facade->client) == NULL) {
        return (int32_t)RA_ERR_NOT_SIGNED_IN;
    }
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT void ra_facade_evaluate_frame(void* handle,
                                               int64_t frame_index) {
    (void)frame_index;
    if (handle == NULL) return;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return;
    rc_client_do_frame(facade->client);
}

RA_FACADE_EXPORT void ra_facade_idle(void* handle) {
    if (handle == NULL) return;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return;
    rc_client_idle(facade->client);
    facade->load_state_snapshot = (int32_t)rc_client_get_load_game_state(facade->client);
}

RA_FACADE_EXPORT void ra_facade_reset(void* handle) {
    if (handle == NULL) return;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return;
    rc_client_reset(facade->client);
}

RA_FACADE_EXPORT void ra_facade_unload_game(void* handle) {
    if (handle == NULL) return;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return;
    facade_lock(&facade->lock);
    event_queue_clear(&facade->events);
    facade_unlock(&facade->lock);
    if (facade->achievement_list != NULL) {
        rc_client_destroy_achievement_list(facade->achievement_list);
        facade->achievement_list = NULL;
    }
    facade->generation++;
    rc_client_unload_game(facade->client);
    facade->load_state_snapshot = (int32_t)RC_CLIENT_LOAD_GAME_STATE_NONE;
}

RA_FACADE_EXPORT int32_t ra_facade_get_load_state(void* handle) {
    if (handle == NULL) return (int32_t)RA_LOAD_STATE_IDLE;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_LOAD_STATE_IDLE;
    int s = rc_client_get_load_game_state(facade->client);
    switch (s) {
        case RC_CLIENT_LOAD_GAME_STATE_NONE:               return (int32_t)RA_LOAD_STATE_IDLE;
        case RC_CLIENT_LOAD_GAME_STATE_AWAIT_LOGIN:        return (int32_t)RA_LOAD_STATE_AWAITING_LOGIN;
        case RC_CLIENT_LOAD_GAME_STATE_IDENTIFYING_GAME:   return (int32_t)RA_LOAD_STATE_IDENTIFYING;
        case RC_CLIENT_LOAD_GAME_STATE_STARTING_SESSION:   return (int32_t)RA_LOAD_STATE_STARTING;
        case RC_CLIENT_LOAD_GAME_STATE_DONE:               return (int32_t)RA_LOAD_STATE_READY;
        case RC_CLIENT_LOAD_GAME_STATE_ABORTED:            return (int32_t)RA_LOAD_STATE_ABORTED;
        default:                                            return (int32_t)RA_LOAD_STATE_FAILED;
    }
}

RA_FACADE_EXPORT int32_t ra_facade_get_game_info(void* handle,
                                                 ra_game_info_t* out) {
    if (handle == NULL || out == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_NULL_HANDLE;

    const rc_client_game_t* game = rc_client_get_game_info(facade->client);
    memset(out, 0, sizeof(*out));
    out->state = (int32_t)ra_facade_get_load_state(handle);
    out->hardcore_enabled = rc_client_get_hardcore_enabled(facade->client);
    if (game != NULL) {
        out->game_id = game->id;
    }
    out->has_achievements = rc_client_has_achievements(facade->client);
    out->has_leaderboards = rc_client_has_leaderboards(facade->client);
    return (int32_t)RA_OK;
}


RA_FACADE_EXPORT int32_t ra_facade_set_memory_reader(void* handle,
                                                     ra_facade_read_memory_fn fn,
                                                     void* userdata) {
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    ra_facade_t* facade = (ra_facade_t*)handle;
    facade->read_fn = fn;
    facade->read_userdata = userdata;
    return (int32_t)RA_OK;
}


RA_FACADE_EXPORT int32_t ra_facade_hash_nes_rom(const uint8_t* rom_bytes,
                                                int32_t rom_len,
                                                char* out_hash) {
    if (rom_bytes == NULL || rom_len <= 0) return (int32_t)RA_ERR_INVALID_ARG;
    if (out_hash == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    int ok = rc_hash_generate_from_buffer(out_hash, RC_CONSOLE_NINTENDO,
                                          rom_bytes, (size_t)rom_len);
    if (!ok) return (int32_t)RA_ERR_INTERNAL;
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_get_user_game_summary(void* handle,
                                                         ra_user_game_summary_t* out) {
    if (handle == NULL || out == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_DESTROYED;
    memset(out, 0, sizeof(*out));
    if (rc_client_get_user_info(facade->client) == NULL) {
        return (int32_t)RA_ERR_NOT_SIGNED_IN;
    }
    if (rc_client_is_game_loaded(facade->client) == 0) {
        return (int32_t)RA_ERR_NO_GAME;
    }
    rc_client_user_game_summary_t summary;
    memset(&summary, 0, sizeof(summary));
    rc_client_get_user_game_summary(facade->client, &summary);
    out->num_core_achievements = summary.num_core_achievements;
    out->num_unofficial_achievements = summary.num_unofficial_achievements;
    out->num_unlocked_achievements = summary.num_unlocked_achievements;
    out->num_unsupported_achievements = summary.num_unsupported_achievements;
    out->points_core = summary.points_core;
    out->points_unlocked = summary.points_unlocked;
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_get_game_summary(void* handle,
                                                    ra_game_summary_t* out) {
    if (handle == NULL || out == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_DESTROYED;
    memset(out, 0, sizeof(*out));
    const rc_client_game_t* game = rc_client_get_game_info(facade->client);
    if (game == NULL) return (int32_t)RA_ERR_NO_GAME;
    out->id = game->id;
    copy_truncated(out->title, sizeof(out->title), game->title);
    copy_truncated(out->hash, sizeof(out->hash), game->hash);
    copy_truncated(out->badge_name, sizeof(out->badge_name), game->badge_name);
    if (game->badge_url != NULL) {
        copy_truncated(out->image_url, sizeof(out->image_url), game->badge_url);
    } else if (game->badge_name[0] != '\0') {
        if (rc_client_game_get_image_url(game, out->image_url,
                                         sizeof(out->image_url)) != RC_OK) {
            out->image_url[0] = '\0';
        }
    }
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_wait_for_load_settle(void* handle,
                                                        int32_t timeout_ms,
                                                        int32_t poll_ms,
                                                        int32_t* out_state) {
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_DESTROYED;
    if (poll_ms <= 0) poll_ms = 50;
    if (timeout_ms <= 0) timeout_ms = 1000;
    int32_t elapsed = 0;
    int32_t observed = (int32_t)RA_LOAD_STATE_IDLE;
    while (elapsed < timeout_ms) {
        observed = (int32_t)rc_client_get_load_game_state(facade->client);
        switch (observed) {
            case RC_CLIENT_LOAD_GAME_STATE_DONE:
            case RC_CLIENT_LOAD_GAME_STATE_ABORTED:
                if (out_state) *out_state = (int32_t)RA_LOAD_STATE_READY;
                if (observed == RC_CLIENT_LOAD_GAME_STATE_ABORTED && out_state) {
                    *out_state = (int32_t)RA_LOAD_STATE_ABORTED;
                }
                return (int32_t)RA_OK;
            default:
                break;
        }
        if (observed == RC_CLIENT_LOAD_GAME_STATE_NONE ||
            observed == RC_CLIENT_LOAD_GAME_STATE_AWAIT_LOGIN) {
            if (observed == RC_CLIENT_LOAD_GAME_STATE_AWAIT_LOGIN) {
                rc_client_idle(facade->client);
                if (out_state) *out_state = (int32_t)RA_LOAD_STATE_FAILED;
                return (int32_t)RA_OK;
            }
            if (out_state) *out_state = (int32_t)RA_LOAD_STATE_FAILED;
            return (int32_t)RA_OK;
        }
        rc_client_idle(facade->client);
        facade_sleep_ms(poll_ms);
        elapsed += poll_ms;
    }
    if (out_state) *out_state = observed;
    return (int32_t)RA_ERR_INTERNAL;
}

RA_FACADE_EXPORT int32_t ra_facade_badge_url(const char* badge_name,
                                             char* out_url,
                                             int32_t out_url_capacity) {
    if (badge_name == NULL || out_url == NULL || out_url_capacity <= 0) {
        return (int32_t)RA_ERR_INVALID_ARG;
    }
    memset(out_url, 0, (size_t)out_url_capacity);
    static const char prefix[] = "https://retroachievements.org/Images/";
    static const char suffix[] = ".png";
    size_t prefix_len = sizeof(prefix) - 1;
    size_t badge_len = strlen(badge_name);
    size_t suffix_len = sizeof(suffix) - 1;
    if (prefix_len + badge_len + suffix_len + 1 > (size_t)out_url_capacity) {
        return (int32_t)RA_ERR_BUFFER_TOO_SMALL;
    }
    memcpy(out_url, prefix, prefix_len);
    memcpy(out_url + prefix_len, badge_name, badge_len);
    memcpy(out_url + prefix_len + badge_len, suffix, suffix_len + 1);
    return (int32_t)RA_OK;
}


RA_FACADE_EXPORT int32_t ra_facade_progress_size(void* handle) {
    if (handle == NULL) return 0;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return 0;
    if (rc_client_is_game_loaded(facade->client) == 0) return 0;
    size_t n = rc_client_progress_size(facade->client);
    if (n > 0x7FFFFFFF) return 0x7FFFFFFF;
    return (int32_t)n;
}

RA_FACADE_EXPORT int32_t ra_facade_serialize_progress(void* handle,
                                                      uint8_t* out,
                                                      int32_t out_capacity) {
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    if (out == NULL || out_capacity < 0) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    if (rc_client_is_game_loaded(facade->client) == 0) return 0;
    int n = rc_client_serialize_progress_sized(facade->client, out, (size_t)out_capacity);
    if (n < 0) {
        return (int32_t)RA_ERR_BUFFER_TOO_SMALL;
    }
    return (int32_t)n;
}

RA_FACADE_EXPORT int32_t ra_facade_restore_progress(void* handle,
                                                    const uint8_t* data,
                                                    int32_t data_len) {
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    if (data == NULL || data_len < 0) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    if (rc_client_is_game_loaded(facade->client) == 0) return (int32_t)RA_ERR_NO_GAME;
    int rc = rc_client_deserialize_progress_sized(facade->client, data, (size_t)data_len);
    if (rc != 0) {
        rc_client_reset(facade->client);
        return (int32_t)RA_ERR_INTERNAL;
    }
    return (int32_t)RA_OK;
}


RA_FACADE_EXPORT int32_t ra_facade_poll_event(void* handle, ra_event_t* out) {
    if (handle == NULL || out == NULL) return 0;
    ra_facade_t* facade = (ra_facade_t*)handle;
    facade_lock(&facade->lock);
    int popped = event_queue_pop(&facade->events, out);
    facade_unlock(&facade->lock);
    return popped;
}

RA_FACADE_EXPORT void ra_facade_clear_events(void* handle) {
    if (handle == NULL) return;
    ra_facade_t* facade = (ra_facade_t*)handle;
    facade_lock(&facade->lock);
    event_queue_clear(&facade->events);
    facade_unlock(&facade->lock);
}


RA_FACADE_EXPORT int32_t ra_facade_has_achievements(void* handle) {
    if (handle == NULL) return 0;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return 0;
    return rc_client_has_achievements(facade->client) != 0 ? 1 : 0;
}

RA_FACADE_EXPORT int32_t ra_facade_create_achievement_list(void* handle,
                                                           int32_t category,
                                                           int32_t grouping) {
    if (handle == NULL) return (int32_t)RA_ERR_NULL_HANDLE;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->client == NULL) return (int32_t)RA_ERR_DESTROYED;
    if (rc_client_get_user_info(facade->client) == NULL) {
        return (int32_t)RA_ERR_NOT_SIGNED_IN;
    }
    if (rc_client_is_game_loaded(facade->client) == 0) {
        return (int32_t)RA_ERR_NO_GAME;
    }
    if (facade->achievement_list != NULL) {
        rc_client_destroy_achievement_list(facade->achievement_list);
        facade->achievement_list = NULL;
    }
    facade->achievement_list = rc_client_create_achievement_list(
        facade->client, category, grouping);
    if (facade->achievement_list == NULL) {
        return (int32_t)RA_ERR_INTERNAL;
    }
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_achievement_list_bucket_count(void* handle) {
    if (handle == NULL) return 0;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->achievement_list == NULL) return 0;
    if (facade->achievement_list->num_buckets > 0x7FFFFFFF) return 0x7FFFFFFF;
    return (int32_t)facade->achievement_list->num_buckets;
}

RA_FACADE_EXPORT int32_t ra_facade_get_achievement_bucket(void* handle,
                                                          int32_t bucket_index,
                                                          ra_achievement_bucket_t* out) {
    if (handle == NULL || out == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->achievement_list == NULL) return (int32_t)RA_ERR_NO_GAME;
    if (bucket_index < 0 || (uint32_t)bucket_index >= facade->achievement_list->num_buckets) {
        return (int32_t)RA_ERR_INVALID_ARG;
    }
    const rc_client_achievement_bucket_t* b =
        &facade->achievement_list->buckets[bucket_index];
    memset(out, 0, sizeof(*out));
    out->bucket_type = (int32_t)b->bucket_type;
    out->subset_id = (int32_t)b->subset_id;
    if (b->num_achievements > 0x7FFFFFFF) {
        out->achievement_count = 0x7FFFFFFF;
    } else {
        out->achievement_count = (int32_t)b->num_achievements;
    }
    copy_truncated(out->label, sizeof(out->label), b->label);
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT int32_t ra_facade_get_achievement_at(void* handle,
                                                      int32_t bucket_index,
                                                      int32_t achievement_index,
                                                      ra_achievement_t* out) {
    if (handle == NULL || out == NULL) return (int32_t)RA_ERR_INVALID_ARG;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->achievement_list == NULL) return (int32_t)RA_ERR_NO_GAME;
    if (bucket_index < 0 || (uint32_t)bucket_index >= facade->achievement_list->num_buckets) {
        return (int32_t)RA_ERR_INVALID_ARG;
    }
    const rc_client_achievement_bucket_t* b =
        &facade->achievement_list->buckets[bucket_index];
    if (achievement_index < 0 || (uint32_t)achievement_index >= b->num_achievements) {
        return (int32_t)RA_ERR_INVALID_ARG;
    }
    const rc_client_achievement_t* a = b->achievements[achievement_index];
    memset(out, 0, sizeof(*out));
    out->id = (int32_t)a->id;
    out->points = (int32_t)a->points;
    out->state = (int32_t)a->state;
    out->category = (int32_t)a->category;
    out->bucket = (int32_t)a->bucket;
    out->measured_percent = a->measured_percent;
    copy_truncated(out->title, sizeof(out->title), a->title);
    copy_truncated(out->description, sizeof(out->description), a->description);
    copy_truncated(out->badge_name, sizeof(out->badge_name), a->badge_name);
    copy_truncated(out->badge_url_unlocked, sizeof(out->badge_url_unlocked), a->badge_url);
    copy_truncated(out->badge_url_locked, sizeof(out->badge_url_locked), a->badge_locked_url);
    copy_truncated(out->measured_progress, sizeof(out->measured_progress), a->measured_progress);
    return (int32_t)RA_OK;
}

RA_FACADE_EXPORT void ra_facade_destroy_achievement_list(void* handle) {
    if (handle == NULL) return;
    ra_facade_t* facade = (ra_facade_t*)handle;
    if (facade->achievement_list == NULL) return;
    rc_client_destroy_achievement_list(facade->achievement_list);
    facade->achievement_list = NULL;
}


RA_FACADE_EXPORT const char* ra_facade_rcheevos_version(void) {
    return "12.4.0";
}

RA_FACADE_EXPORT const char* ra_facade_version(void) {
    return RA_FACADE_VERSION_STRING;
}
