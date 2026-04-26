import os
import queue
import subprocess
import threading
import time

import streamlit as st


def _start_java_process(jar_path: str) -> subprocess.Popen:
    # Use stderr=STDOUT so we only have to read one stream.
    return subprocess.Popen(
        ["java", "-jar", jar_path],
        stdin=subprocess.PIPE,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        bufsize=1,  # line-buffered
    )


def _resolve_jar_path(jar_path: str) -> str:
    jar_path = (jar_path or "").strip().strip('"')
    if not jar_path:
        jar_path = "filesystem.jar"
    return os.path.abspath(jar_path)


def _ensure_backend():
    if "proc" in st.session_state and st.session_state.proc and st.session_state.proc.poll() is None:
        return

    jar_path = _resolve_jar_path(st.session_state.get("jar_path") or os.environ.get("FS_JAR_PATH") or "filesystem.jar")
    if not os.path.exists(jar_path):
        raise FileNotFoundError(f"Jar not found: {jar_path}")

    proc = _start_java_process(jar_path)
    q: queue.Queue[str] = queue.Queue()

    def _reader():
        try:
            assert proc.stdout is not None
            for line in proc.stdout:
                q.put(line)
        except Exception as e:  # noqa: BLE001
            q.put(f"ERR reader thread: {e}\n")

    t = threading.Thread(target=_reader, daemon=True)
    t.start()

    st.session_state.proc = proc
    st.session_state.out_q = q
    st.session_state.last_output = ""


def _send_command(cmd: str):
    _ensure_backend()
    proc: subprocess.Popen = st.session_state.proc
    if proc.poll() is not None:
        raise RuntimeError("Java process is not running (did the jar start successfully?)")
    if proc.stdin is None:
        raise RuntimeError("Java stdin not available")
    proc.stdin.write(cmd + "\n")
    proc.stdin.flush()


def _drain_output(max_wait_s: float = 1.0, quiet_s: float = 0.15) -> str:
    _ensure_backend()
    q: queue.Queue[str] = st.session_state.out_q

    lines: list[str] = []
    deadline = time.time() + max_wait_s
    last_rx = time.time()

    while time.time() < deadline:
        try:
            line = q.get(timeout=0.05)
            lines.append(line)
            last_rx = time.time()
        except queue.Empty:
            if time.time() - last_rx >= quiet_s:
                break

    return "".join(lines)


def _run_and_collect(cmd: str) -> str:
    _send_command(cmd)
    out = _drain_output()
    if out:
        st.session_state.last_output = out
    return out


def _get_tree() -> str:
    _send_command("tree")
    tree = _drain_output(max_wait_s=2.0, quiet_s=0.2)
    st.session_state.last_output = tree
    return tree


st.set_page_config(page_title="Java FileSystem CLI", layout="centered")
st.title("Java File System (CLI backend)")

with st.sidebar:
    st.caption(f"Working directory: `{os.getcwd()}`")
    st.text_input(
        "Jar path",
        key="jar_path",
        value=os.environ.get("FS_JAR_PATH", "filesystem.jar"),
        help="Path to your jar file. You can also set FS_JAR_PATH env var.",
    )
    st.caption(f"Resolved jar path: `{_resolve_jar_path(st.session_state.get('jar_path'))}`")
    col_a, col_b = st.columns(2)
    with col_a:
        if st.button("Start / Restart"):
            # Best-effort shutdown of prior process
            old = st.session_state.get("proc")
            if old and old.poll() is None:
                try:
                    if old.stdin:
                        old.stdin.write("exit\n")
                        old.stdin.flush()
                except Exception:  # noqa: BLE001
                    pass
                try:
                    old.terminate()
                except Exception:  # noqa: BLE001
                    pass
            st.session_state.pop("proc", None)
            st.session_state.pop("out_q", None)
            try:
                _ensure_backend()
                st.success("Backend started")
            except Exception as e:  # noqa: BLE001
                st.error(str(e))
    with col_b:
        if st.button("Show Tree"):
            try:
                tree = _get_tree()
                st.code(tree or "(no output)")
            except Exception as e:  # noqa: BLE001
                st.error(str(e))

folder_path = st.text_input("Folder path", placeholder="e.g. a/b/c")

file_col1, file_col2 = st.columns([3, 1])
with file_col1:
    file_path = st.text_input("File path", placeholder="e.g. a/b/file.txt")
with file_col2:
    file_size = st.number_input("Size", min_value=0, step=1, value=0)

btn_col1, btn_col2 = st.columns(2)
with btn_col1:
    if st.button("Create Folder", use_container_width=True):
        if not folder_path.strip():
            st.error("Enter a folder path")
        else:
            try:
                out = _run_and_collect(f"mkdir {folder_path.strip()}")
                if out:
                    st.code(out)
                tree = _get_tree()
                st.code(tree or "(no output)")
            except Exception as e:  # noqa: BLE001
                st.error(str(e))

with btn_col2:
    if st.button("Create File", use_container_width=True):
        if not file_path.strip():
            st.error("Enter a file path")
        else:
            try:
                out = _run_and_collect(f"touch {file_path.strip()} {int(file_size)}")
                if out:
                    st.code(out)
                tree = _get_tree()
                st.code(tree or "(no output)")
            except Exception as e:  # noqa: BLE001
                st.error(str(e))

with st.expander("Last raw backend output", expanded=False):
    st.code(st.session_state.get("last_output") or "")

