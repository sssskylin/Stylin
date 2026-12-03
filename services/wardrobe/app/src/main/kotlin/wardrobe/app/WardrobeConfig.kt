package wardrobe.app

import common.config.Env
import wardrobe.infrastructure.s3.S3Config
import java.time.Duration

fun s3ConfigFromEnv() = S3Config(
    bucket = Env.required("S3_BUCKET"),
    region = Env.optional("S3_REGION") ?: "us-east-1",
    endpoint = Env.optional("S3_ENDPOINT"),
    publicEndpoint = Env.optional("S3_PUBLIC_ENDPOINT"),
    accessKey = Env.optional("S3_ACCESS_KEY"),
    secretKey = Env.optional("S3_SECRET_KEY"),
    pathStyle = Env.optional("S3_PATH_STYLE")?.toBoolean() ?: false,
    urlTtl = Duration.ofSeconds(Env.long("S3_URL_TTL_SECONDS", 3600)),
    createBucket = Env.optional("S3_CREATE_BUCKET")?.toBoolean() ?: false,
)
