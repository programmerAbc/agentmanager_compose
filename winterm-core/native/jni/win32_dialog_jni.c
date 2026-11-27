#define UNICODE
#define _UNICODE
#define COBJMACROS
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <shobjidl.h>
#include <dwmapi.h>
#include <jni.h>
#include <stdlib.h>
#include <wchar.h>

#ifndef DWMWA_USE_IMMERSIVE_DARK_MODE
#define DWMWA_USE_IMMERSIVE_DARK_MODE 20
#endif
#ifndef DWMWA_WINDOW_CORNER_PREFERENCE
#define DWMWA_WINDOW_CORNER_PREFERENCE 33
#endif
#ifndef DWMWA_BORDER_COLOR
#define DWMWA_BORDER_COLOR 34
#endif
#ifndef DWMWA_CAPTION_COLOR
#define DWMWA_CAPTION_COLOR 35
#endif
#ifndef DWMWA_TEXT_COLOR
#define DWMWA_TEXT_COLOR 36
#endif
#ifndef DWMWCP_ROUND
#define DWMWCP_ROUND 2
#endif
#ifndef DWMWCP_DONOTROUND
#define DWMWCP_DONOTROUND 1
#endif

static wchar_t* jstringToWcharDlg(JNIEnv* env, jstring jstr) {
    if (!jstr) return NULL;
    jsize len = (*env)->GetStringLength(env, jstr);
    const jchar* chars = (*env)->GetStringChars(env, jstr, NULL);
    if (!chars) return NULL;
    wchar_t* out = (wchar_t*)malloc((size_t)(len + 1) * sizeof(wchar_t));
    if (out) {
        memcpy(out, chars, (size_t)len * sizeof(wchar_t));
        out[len] = L'\0';
    }
    (*env)->ReleaseStringChars(env, jstr, chars);
    return out;
}

JNIEXPORT jlong JNICALL Java_com_winterm_nativebridge_Win32DialogNative_nativeGetForegroundWindow(
    JNIEnv* env, jclass clazz
) {
    (void)env; (void)clazz;
    return (jlong)(intptr_t)GetForegroundWindow();
}

JNIEXPORT void JNICALL Java_com_winterm_nativebridge_Win32DialogNative_nativeApplyTitleBarTheme(
    JNIEnv* env, jclass clazz,
    jstring jWindowTitle, jboolean darkMode,
    jint captionColorBgr, jint textColorBgr, jint borderColorBgr
) {
    (void)clazz;
    HWND hwnd = NULL;
    wchar_t* wTitle = jstringToWcharDlg(env, jWindowTitle);
    if (wTitle) {
        hwnd = FindWindowW(NULL, wTitle);
        free(wTitle);
    }
    if (!hwnd) {
        hwnd = GetForegroundWindow();
    }
    if (!hwnd) return;

    BOOL dark = darkMode ? TRUE : FALSE;
    DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, &dark, sizeof(dark));

    if (captionColorBgr >= 0) {
        COLORREF caption = (COLORREF)captionColorBgr;
        DwmSetWindowAttribute(hwnd, DWMWA_CAPTION_COLOR, &caption, sizeof(caption));
    }
    if (textColorBgr >= 0) {
        COLORREF text = (COLORREF)textColorBgr;
        DwmSetWindowAttribute(hwnd, DWMWA_TEXT_COLOR, &text, sizeof(text));
    }
    if (borderColorBgr >= 0) {
        COLORREF border = (COLORREF)borderColorBgr;
        DwmSetWindowAttribute(hwnd, DWMWA_BORDER_COLOR, &border, sizeof(border));
    }
}

JNIEXPORT jstring JNICALL Java_com_winterm_nativebridge_Win32DialogNative_nativePickFolder(
    JNIEnv* env, jclass clazz, jstring jTitle, jlong ownerHwnd
) {
    (void)clazz;
    HRESULT hrInit = CoInitializeEx(NULL, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
    BOOL needUninit = SUCCEEDED(hrInit);
    if (FAILED(hrInit) && hrInit != RPC_E_CHANGED_MODE) {
        return NULL;
    }

    jstring result = NULL;
    IFileOpenDialog* pDialog = NULL;
    HRESULT hr = CoCreateInstance(
        &CLSID_FileOpenDialog,
        NULL,
        CLSCTX_INPROC_SERVER,
        &IID_IFileOpenDialog,
        (void**)&pDialog
    );

    if (SUCCEEDED(hr) && pDialog) {
        DWORD dwOptions = 0;
        if (SUCCEEDED(IFileOpenDialog_GetOptions(pDialog, &dwOptions))) {
            IFileOpenDialog_SetOptions(
                pDialog,
                dwOptions | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST
            );
        }

        wchar_t* wTitle = jstringToWcharDlg(env, jTitle);
        if (wTitle) {
            IFileOpenDialog_SetTitle(pDialog, wTitle);
            free(wTitle);
        }

        HWND hwnd = (ownerHwnd != 0) ? (HWND)(intptr_t)ownerHwnd : GetForegroundWindow();
        hr = IFileOpenDialog_Show(pDialog, hwnd);
        if (SUCCEEDED(hr)) {
            IShellItem* pItem = NULL;
            if (SUCCEEDED(IFileOpenDialog_GetResult(pDialog, &pItem)) && pItem) {
                PWSTR pszPath = NULL;
                if (SUCCEEDED(IShellItem_GetDisplayName(pItem, SIGDN_FILESYSPATH, &pszPath)) && pszPath) {
                    result = (*env)->NewString(env, (const jchar*)pszPath, (jsize)wcslen(pszPath));
                    CoTaskMemFree(pszPath);
                }
                IShellItem_Release(pItem);
            }
        }
        IFileOpenDialog_Release(pDialog);
    }

    if (needUninit) {
        CoUninitialize();
    }
    return result;
}
