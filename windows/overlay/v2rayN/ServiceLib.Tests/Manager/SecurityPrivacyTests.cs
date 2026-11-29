using Xunit;
using ServiceLib.Services;
using ServiceLib.Common;
namespace ServiceLib.Tests.Manager;
public class SecurityPrivacyTests
{
    [Fact] public void RejectsInsecureOrCrossOriginRedirects()
    {
        var origin = new Uri("https://example.com/sub");
        Assert.True(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("https://example.com/next")));
        Assert.False(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("http://example.com/next")));
        Assert.False(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("https://other.example/next")));
        Assert.False(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("https://example.com:8443/next")));
    }
    [Fact] public void RedactsUrlsAndSecrets()
    {
        var result = Logging.Redact("https://example.com/private?token=secret password=abc");
        Assert.DoesNotContain("example.com", result);
        Assert.DoesNotContain("abc", result);
    }
    [Theory]
    [InlineData("Authorization: Bearer private-value", "private-value")]
    [InlineData("Cookie: session=first-secret; other=second-secret", "second-secret")]
    [InlineData("{\"access_token\":\"json-secret\"}", "json-secret")]
    [InlineData("api-key: secret-key", "secret-key")]
    public void RedactsFullCredentials(string input, string secret)
    {
        Assert.DoesNotContain(secret, Logging.Redact(input));
    }
}