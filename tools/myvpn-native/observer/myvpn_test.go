package observatory

import "testing"

func TestMyVPNHealth(t *testing.T) {
	for _, tc := range []struct {
		url    string
		strict bool
	}{
		{"https://example.test/generate_204#myvpn-204", true},
		{"https://example.test/generate_204", false},
		{"https://example.test/other", false},
	} {
		o := &Observer{config: &Config{ProbeUrl: tc.url}}
		for _, status := range []int{200, 204, 302, 403, 451, 500} {
			if (o.checkMyVPNStatus(status) == nil) != (!tc.strict || status == 204) {
				t.Fatalf("strict=%t code=%d", tc.strict, status)
			}
		}
	}
}

func TestMyVPNRoute(t *testing.T) {
	o := &Observer{config: &Config{ProbeUrl: "http://example.test/#myvpn-204"}}
	for _, tc := range []struct {
		main, reserve int
		want          string
	}{
		{110, 5, "reserve"}, {7, 20, "main"}, {10, 10, "main"}, {0, 10, "only-reserve"}, {10, 0, "only-main"}, {0, 0, "down"},
	} {
		o.updateStatusForResult("proxy-proxy-1-A", &ProbeResult{Alive: tc.main > 0, Delay: int64(tc.main)})
		o.updateStatusForResult("proxy-proxy-2-B", &ProbeResult{Alive: tc.reserve > 0, Delay: int64(tc.reserve)})
		if got := o.myVPNChoice(); got != tc.want {
			t.Fatalf("want %s, got %s", tc.want, got)
		}
	}
}
