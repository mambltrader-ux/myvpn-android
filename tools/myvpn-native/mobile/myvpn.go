package libv2ray

import (
	"github.com/xtls/xray-core/app/observatory"
	"github.com/xtls/xray-core/features/extension"
)

// Called with coreMutex held, before the observer starts. Ignore callbacks
// from a stopped instance, including an old probe completing during a reload.
func (x *CoreController) watchMyVPN() {
	inst := x.coreInstance
	monitor, ok := inst.GetFeature(extension.ObservatoryType()).(*observatory.Observer)
	if !ok || !monitor.MyVPNStrict() {
		return
	}
	x.CallbackHandler.OnEmitStatus(246, "checking")
	monitor.MyVPNReport = func(choice string) {
		x.coreMutex.Lock()
		defer x.coreMutex.Unlock()
		if x.IsRunning && x.coreInstance == inst {
			x.CallbackHandler.OnEmitStatus(246, choice)
		}
	}
}
