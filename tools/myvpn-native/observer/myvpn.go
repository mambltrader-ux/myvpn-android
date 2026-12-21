package observatory

import (
	"net/http"
	"strings"

	"github.com/xtls/xray-core/common/errors"
)

// Only the transient MyVPN pair sets this fragment. HTTP never sends a fragment
// to the remote host. User-configured observatories retain their normal behavior.
func (o *Observer) MyVPNStrict() bool {
	return o.config != nil && strings.HasSuffix(o.config.ProbeUrl, "#myvpn-204")
}

func (o *Observer) checkMyVPNStatus(code int) error {
	if o.MyVPNStrict() && code != http.StatusNoContent {
		return errors.New("unexpected response to MyVPN availability check: ", code)
	}
	return nil
}

// Match LeastPingStrategy.PickOutbound, including its first-on-tie behavior.
// Return only the role of the next preferred route, never profile names or URLs.
func (o *Observer) myVPNChoice() string {
	o.statusLock.Lock()
	defer o.statusLock.Unlock()
	best := int64(99999999)
	choice := "down"
	alive := 0
	for _, status := range o.status {
		role := ""
		switch {
		case strings.HasPrefix(status.OutboundTag, "proxy-proxy-1-"):
			role = "main"
		case strings.HasPrefix(status.OutboundTag, "proxy-proxy-2-"):
			role = "reserve"
		default:
			continue
		}
		if status.Alive && status.Delay < 99999999 {
			alive++
			if status.Delay < best {
				choice, best = role, status.Delay
			}
		}
	}
	if alive == 1 {
		return "only-" + choice
	}
	return choice
}
