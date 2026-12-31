@org.springframework.modulith.ApplicationModule(
    displayName = "Operations",
    allowedDependencies = {
      "media :: api",
      "member :: api",
      "notification :: api",
      "common"
    })
package com.townpet.operations;
