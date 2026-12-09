#ifndef RC_EXPORT_H
#define RC_EXPORT_H




#if !defined(RC_SHARED) && !defined(RC_STATIC) && !defined(RC_IMPORT)
  #define RC_STATIC
#endif

#if (defined(RC_SHARED) && defined(RC_STATIC)) || (defined(RC_SHARED) && defined(RC_IMPORT)) || (defined(RC_STATIC) && defined(RC_IMPORT))
  #error RC_SHARED, RC_STATIC, and RC_IMPORT are mutually exclusive
#endif



#if defined(__cplusplus) && !defined(CXX_BUILD)
  #define RC_BEGIN_C_DECLS extern "C" {
  #define RC_END_C_DECLS }
#else
  #define RC_BEGIN_C_DECLS
  #define RC_END_C_DECLS
#endif



#if defined(_WIN32)
  #define RC_CCONV __cdecl
#elif defined(__GNUC__) && defined(__i386__)
  #define RC_CCONV __attribute__((cdecl))
#else
  #define RC_CCONV
#endif



#ifdef RC_SHARED
  #if defined(_WIN32)
    #define RC_EXPORT __declspec(dllexport)
  #elif defined(__GNUC__) && __GNUC__ >= 4
    #define RC_EXPORT __attribute__((visibility("default")))
  #else
    #define RC_EXPORT
  #endif
#endif

#ifdef RC_IMPORT
  #if defined(_WIN32)
    #define RC_EXPORT __declspec(dllimport)
  #elif defined(__GNUC__) && __GNUC__ >= 4
    #define RC_EXPORT __attribute__((visibility("default")))
  #else
    #define RC_EXPORT
  #endif
#endif

#ifdef RC_STATIC
  #if defined(__GNUC__) && __GNUC__ >= 4
    #define RC_EXPORT __attribute__((visibility("default")))
  #else
    #define RC_EXPORT
  #endif
#endif

#endif
