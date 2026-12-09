
#ifndef NESTLIN_RA_FACADE_H
#define NESTLIN_RA_FACADE_H

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

#if defined(_WIN32)
#  if defined(RA_FACADE_BUILDING)
#    define RA_FACADE_EXPORT __declspec(dllexport)
#  else
#    define RA_FACADE_EXPORT __declspec(dllimport)
#  endif
#else
#  define RA_FACADE_EXPORT __attribute__((visibility("default")))
#endif


typedef enum ra_status_e {
    RA_OK                    =  0,
    RA_ERR_NULL_HANDLE       = -1,
    RA_ERR_INVALID_ARG       = -2,
    RA_ERR_BUFFER_TOO_SMALL  = -3,
    RA_ERR_NO_GAME           = -4,
    RA_ERR_LIBRARY_STATE     = -5,
    RA_ERR_NOT_SIGNED_IN     = -6,
    RA_ERR_INTERNAL          = -7,
    RA_ERR_DESTROYED         = -8
} ra_status_t;


typedef enum ra_load_state_e {
    RA_LOAD_STATE_IDLE            = 0,
    RA_LOAD_STATE_AWAITING_LOGIN  = 1,
    RA_LOAD_STATE_IDENTIFYING     = 2,
    RA_LOAD_STATE_STARTING        = 3,
    RA_LOAD_STATE_READY           = 4,
    RA_LOAD_STATE_FAILED          = 5,
    RA_LOAD_STATE_ABORTED         = 6
} ra_load_state_t;


typedef enum ra_event_type_e {
    RA_EVENT_NONE                            =  0,
    RA_EVENT_ACHIEVEMENT_TRIGGERED           =  1,
    RA_EVENT_ACHIEVEMENT_CHALLENGE_SHOW      =  2,
    RA_EVENT_ACHIEVEMENT_CHALLENGE_HIDE      =  3,
    RA_EVENT_ACHIEVEMENT_PROGRESS_SHOW       =  4,
    RA_EVENT_ACHIEVEMENT_PROGRESS_HIDE       =  5,
    RA_EVENT_ACHIEVEMENT_PROGRESS_UPDATE     =  6,
    RA_EVENT_LEADERBOARD_STARTED             =  7,
    RA_EVENT_LEADERBOARD_FAILED              =  8,
    RA_EVENT_LEADERBOARD_SUBMITTED           =  9,
    RA_EVENT_LEADERBOARD_TRACKER_SHOW        = 10,
    RA_EVENT_LEADERBOARD_TRACKER_HIDE        = 11,
    RA_EVENT_LEADERBOARD_TRACKER_UPDATE      = 12,
    RA_EVENT_LEADERBOARD_SCOREBOARD          = 13,
    RA_EVENT_GAME_COMPLETED                  = 14,
    RA_EVENT_RESET                           = 15,
    RA_EVENT_SERVER_ERROR                    = 16,
    RA_EVENT_DISCONNECTED                    = 17,
    RA_EVENT_RECONNECTED                     = 18
} ra_event_type_t;


typedef struct ra_game_info_s {
    int32_t  state;
    uint32_t game_id;
    int32_t  has_achievements;
    int32_t  has_leaderboards;
    int32_t  hardcore_enabled;
} ra_game_info_t;


#define RA_FACADE_TITLE_MAX        128
#define RA_FACADE_DESCRIPTION_MAX  256
#define RA_FACADE_BADGE_MAX         16
#define RA_FACADE_ERROR_MAX        256
#define RA_FACADE_API_MAX          128
#define RA_FACADE_TRACKER_MAX       64

#define RA_FACADE_HTTP_URL_MAX            512
#define RA_FACADE_HTTP_BODY_MAX          4096
#define RA_FACADE_HTTP_CONTENT_TYPE_MAX    64

#define RA_FACADE_USERNAME_MAX           128
#define RA_FACADE_DISPLAY_NAME_MAX       128
#define RA_FACADE_AVATAR_URL_MAX         256
#define RA_FACADE_TOKEN_MAX               64

#define RA_FACADE_HASH_LEN                33
#define RA_FACADE_TITLE_BUF_MAX          256
#define RA_FACADE_URL_MAX                512
#define RA_FACADE_BADGE_NAME_MAX          16

typedef struct ra_user_info_s {
    char     username[RA_FACADE_USERNAME_MAX];
    char     display_name[RA_FACADE_DISPLAY_NAME_MAX];
    char     avatar_url[RA_FACADE_AVATAR_URL_MAX];
    char     token[RA_FACADE_TOKEN_MAX];
    uint32_t score;
    uint32_t score_softcore;
    uint32_t num_unread_messages;
} ra_user_info_t;

typedef struct ra_user_game_summary_s {
    uint32_t num_core_achievements;
    uint32_t num_unofficial_achievements;
    uint32_t num_unlocked_achievements;
    uint32_t num_unsupported_achievements;
    uint32_t points_core;
    uint32_t points_unlocked;
} ra_user_game_summary_t;

typedef struct ra_game_summary_s {
    uint32_t id;
    char     title[RA_FACADE_TITLE_BUF_MAX];
    char     hash[RA_FACADE_HASH_LEN];
    char     badge_name[RA_FACADE_BADGE_NAME_MAX];
    char     image_url[RA_FACADE_URL_MAX];
} ra_game_summary_t;

typedef struct ra_event_s {
    int32_t  type;

    uint32_t achievement_id;
    uint32_t achievement_points;
    char     achievement_title[RA_FACADE_TITLE_MAX];
    char     achievement_description[RA_FACADE_DESCRIPTION_MAX];
    char     achievement_badge[RA_FACADE_BADGE_MAX];

    uint32_t leaderboard_id;
    int32_t  leaderboard_format;
    char     leaderboard_tracker[RA_FACADE_TRACKER_MAX];
    int32_t  leaderboard_lower_is_better;

    float    measured_percent;

    int32_t  server_result_code;
    char     server_error_message[RA_FACADE_ERROR_MAX];
    char     server_api_path[RA_FACADE_API_MAX];
    uint32_t server_related_id;
} ra_event_t;


typedef uint32_t (*ra_facade_read_memory_fn)(uint32_t address,
                                             uint8_t* buffer,
                                             uint32_t num_bytes,
                                             void* userdata);


RA_FACADE_EXPORT void* ra_facade_create(const char* server_url,
                                        const char* user_agent);

RA_FACADE_EXPORT int32_t ra_facade_destroy(void* handle);

RA_FACADE_EXPORT int32_t ra_facade_is_signed_in(void* handle);

RA_FACADE_EXPORT int32_t ra_facade_begin_login_with_password(void* handle,
                                                             const char* username,
                                                             const char* password);

RA_FACADE_EXPORT int32_t ra_facade_begin_login_with_token(void* handle,
                                                          const char* username,
                                                          const char* token);

RA_FACADE_EXPORT void ra_facade_logout(void* handle);

typedef enum ra_login_outcome_e {
    RA_LOGIN_OUTCOME_NONE      = 0,
    RA_LOGIN_OUTCOME_SUCCEEDED = 1,
    RA_LOGIN_OUTCOME_FAILED    = 2
} ra_login_outcome_t;

RA_FACADE_EXPORT int32_t ra_facade_take_login_result(void* handle,
                                                      int32_t* out_result,
                                                      char* out_message,
                                                      int32_t message_capacity);

RA_FACADE_EXPORT int32_t ra_facade_get_user_info(void* handle,
                                                 ra_user_info_t* out);


typedef struct ra_http_request_s {
    uint32_t request_id;
    char     url[RA_FACADE_HTTP_URL_MAX];
    char     post_data[RA_FACADE_HTTP_BODY_MAX];
    char     content_type[RA_FACADE_HTTP_CONTENT_TYPE_MAX];
    uint8_t  has_post_data;
    uint8_t  reserved[3];
} ra_http_request_t;

RA_FACADE_EXPORT int32_t ra_facade_dequeue_http_request(void* handle,
                                                        ra_http_request_t* out);

RA_FACADE_EXPORT int32_t ra_facade_complete_http_request(void* handle,
                                                          uint32_t request_id,
                                                          int32_t status,
                                                          const char* body,
                                                          int32_t body_length);


RA_FACADE_EXPORT int32_t ra_facade_prepare_game(void* handle,
                                                const uint8_t* rom_bytes,
                                                int32_t rom_len,
                                                const char* display_name);

RA_FACADE_EXPORT void ra_facade_evaluate_frame(void* handle,
                                               int64_t frame_index);

RA_FACADE_EXPORT void ra_facade_idle(void* handle);

RA_FACADE_EXPORT void ra_facade_reset(void* handle);

RA_FACADE_EXPORT void ra_facade_unload_game(void* handle);

RA_FACADE_EXPORT int32_t ra_facade_get_load_state(void* handle);

RA_FACADE_EXPORT int32_t ra_facade_get_game_info(void* handle,
                                                 ra_game_info_t* out);


RA_FACADE_EXPORT int32_t ra_facade_set_memory_reader(void* handle,
                                                     ra_facade_read_memory_fn fn,
                                                     void* userdata);


RA_FACADE_EXPORT int32_t ra_facade_hash_nes_rom(const uint8_t* rom_bytes,
                                                int32_t rom_len,
                                                char* out_hash);

RA_FACADE_EXPORT int32_t ra_facade_get_user_game_summary(void* handle,
                                                         ra_user_game_summary_t* out);

RA_FACADE_EXPORT int32_t ra_facade_get_game_summary(void* handle,
                                                    ra_game_summary_t* out);

RA_FACADE_EXPORT int32_t ra_facade_wait_for_load_settle(void* handle,
                                                        int32_t timeout_ms,
                                                        int32_t poll_ms,
                                                        int32_t* out_state);

RA_FACADE_EXPORT int32_t ra_facade_badge_url(const char* badge_name,
                                             char* out_url,
                                             int32_t out_url_capacity);


RA_FACADE_EXPORT int32_t ra_facade_progress_size(void* handle);

RA_FACADE_EXPORT int32_t ra_facade_serialize_progress(void* handle,
                                                      uint8_t* out,
                                                      int32_t out_capacity);

RA_FACADE_EXPORT int32_t ra_facade_restore_progress(void* handle,
                                                    const uint8_t* data,
                                                    int32_t data_len);


RA_FACADE_EXPORT int32_t ra_facade_poll_event(void* handle, ra_event_t* out);

RA_FACADE_EXPORT void ra_facade_clear_events(void* handle);


#define RA_FACADE_ACH_TITLE_MAX        128
#define RA_FACADE_ACH_DESCRIPTION_MAX  256
#define RA_FACADE_ACH_BADGE_NAME_MAX    16
#define RA_FACADE_ACH_URL_MAX          512
#define RA_FACADE_ACH_MEASURED_MAX      32
#define RA_FACADE_BUCKET_LABEL_MAX      64

typedef struct ra_achievement_bucket_s {
    int32_t  bucket_type;
    int32_t  subset_id;
    int32_t  achievement_count;
    char     label[RA_FACADE_BUCKET_LABEL_MAX];
} ra_achievement_bucket_t;

typedef struct ra_achievement_s {
    int32_t  id;
    int32_t  points;
    int32_t  state;
    int32_t  category;
    int32_t  bucket;
    float    measured_percent;
    char     title[RA_FACADE_ACH_TITLE_MAX];
    char     description[RA_FACADE_ACH_DESCRIPTION_MAX];
    char     badge_name[RA_FACADE_ACH_BADGE_NAME_MAX];
    char     badge_url_unlocked[RA_FACADE_ACH_URL_MAX];
    char     badge_url_locked[RA_FACADE_ACH_URL_MAX];
    char     measured_progress[RA_FACADE_ACH_MEASURED_MAX];
} ra_achievement_t;

RA_FACADE_EXPORT int32_t ra_facade_has_achievements(void* handle);

RA_FACADE_EXPORT int32_t ra_facade_create_achievement_list(void* handle,
                                                           int32_t category,
                                                           int32_t grouping);

RA_FACADE_EXPORT int32_t ra_facade_achievement_list_bucket_count(void* handle);

RA_FACADE_EXPORT int32_t ra_facade_get_achievement_bucket(void* handle,
                                                          int32_t bucket_index,
                                                          ra_achievement_bucket_t* out);

RA_FACADE_EXPORT int32_t ra_facade_get_achievement_at(void* handle,
                                                      int32_t bucket_index,
                                                      int32_t achievement_index,
                                                      ra_achievement_t* out);

RA_FACADE_EXPORT void ra_facade_destroy_achievement_list(void* handle);


RA_FACADE_EXPORT const char* ra_facade_rcheevos_version(void);

RA_FACADE_EXPORT const char* ra_facade_version(void);

#ifdef __cplusplus
}
#endif

#endif
