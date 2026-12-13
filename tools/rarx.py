"""Extract any archive (rar4/rar5/zip/7z) through the system libarchive (ctypes)."""
import ctypes, os, sys
la = ctypes.CDLL('libarchive.so.13')
la.archive_read_new.restype = ctypes.c_void_p
la.archive_entry_pathname.restype = ctypes.c_char_p
la.archive_entry_pathname_w.restype = ctypes.c_wchar_p
la.archive_entry_size.restype = ctypes.c_int64
la.archive_entry_filetype.restype = ctypes.c_uint
la.archive_error_string.restype = ctypes.c_char_p
for f in ('archive_read_support_format_all', 'archive_read_support_filter_all', 'archive_read_open_filename',
          'archive_read_next_header', 'archive_read_data', 'archive_read_free', 'archive_read_data_skip'):
    getattr(la, f).argtypes = [ctypes.c_void_p] + {'archive_read_open_filename': [ctypes.c_char_p, ctypes.c_size_t],
        'archive_read_next_header': [ctypes.POINTER(ctypes.c_void_p)], 'archive_read_data': [ctypes.c_void_p, ctypes.c_size_t]}.get(f, [])
la.archive_read_data.restype = ctypes.c_ssize_t

def extract(path, out):
    a = la.archive_read_new()
    la.archive_read_support_format_all(a); la.archive_read_support_filter_all(a)
    if la.archive_read_open_filename(a, path.encode(), 1 << 20) != 0:
        raise IOError(la.archive_error_string(a))
    e = ctypes.c_void_p(); files = []
    buf = ctypes.create_string_buffer(1 << 20)
    while True:
        r = la.archive_read_next_header(a, ctypes.byref(e))
        if r == 1: break                      # EOF
        if r < -20: raise IOError(la.archive_error_string(a))
        name = None
        try: name = la.archive_entry_pathname_w(e)
        except Exception: pass
        if not name: name = (la.archive_entry_pathname(e) or b'?').decode('utf-8', 'replace')
        name = name.replace('\\', '/').lstrip('/')
        if la.archive_entry_filetype(e) == 0o040000 or name.endswith('/'):
            la.archive_read_data_skip(a); continue
        dst = os.path.join(out, name); os.makedirs(os.path.dirname(dst) or '.', exist_ok=True)
        with open(dst, 'wb') as f:
            while True:
                n = la.archive_read_data(a, buf, len(buf))
                if n < 0: raise IOError(la.archive_error_string(a))
                if n == 0: break
                f.write(buf.raw[:n])
        files.append(dst)
    la.archive_read_free(a)
    return files

if __name__ == '__main__':
    for x in extract(sys.argv[1], sys.argv[2]): print(x)
