"""Build the Android test flavor from private staging copies of the pinned Go sources."""
from pathlib import Path
import hashlib
import shutil
import sys

project = Path(__file__).resolve().parent
core, wrapper = (Path(arg).resolve() for arg in sys.argv[1:])
obs = core / "app/observatory/observer.go"
lib = wrapper / "libv2ray_main.go"


def checked(path, expected):
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError(f"Unexpected upstream revision of {path.name}")
    return path.read_text()


def once(source, before, after):
    if source.count(before) != 1:
        raise ValueError(f"Unexpected upstream context: {before}")
    return source.replace(before, after)


s = checked(obs, "13695e0edc373d198afe7b423b83ae7f19b9cad666856be4d3cf647040a2f434")
m = checked(lib, "914a0b68e0d895d2ff07d18cfa1e7c307951723d8381ec374d7159cc7b93d81e")
s = once(s, "type Observer struct {", "type Observer struct {\n\tMyVPNReport func(string)")
s = once(s, "\t\tendTime := time.Now()", """\t\tif err := o.checkMyVPNStatus(response.StatusCode); err != nil {
            return err
        }
        endTime := time.Now()""")
s = once(s, "\t\ttime.Sleep(sleepTime)\n\t}\n}", """\t\tif o.MyVPNReport != nil && !o.finished.Done() {
            o.MyVPNReport(o.myVPNChoice())
        }
        time.Sleep(sleepTime)
    }
}""")
# LeastPing reads concurrently with the two health probes. Hand it a stable pair.
s = once(s, "\treturn &ObservationResult{Status: o.status}, nil", """\tif o.MyVPNStrict() {
        o.statusLock.Lock()
        defer o.statusLock.Unlock()
        return proto.Clone(&ObservationResult{Status: o.status}), nil
    }
    return &ObservationResult{Status: o.status}, nil""")
m = once(m, "\tx.IsRunning = true", "\tx.watchMyVPN()\n\tx.IsRunning = true")
for path, text in [(obs, s), (lib, m)]:
    path.write_text(text)
for folder, target in [("observer", obs.parent), ("mobile", wrapper)]:
    for source in (project / folder).glob("*.go"):
        shutil.copyfile(source, target / source.name)
