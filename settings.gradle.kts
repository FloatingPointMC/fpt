rootProject.name = "fpt"

include("fpt-common")
include("fpt-server")
include("fpt-client")
include("fpt-transport-netty")
include("fpt-protocol", "fpt-transport-api", "fpt-transport-netty-tcp", "fpt-transport-netty-websocket")