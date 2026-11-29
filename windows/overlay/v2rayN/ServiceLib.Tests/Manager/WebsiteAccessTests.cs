using Xunit;
using ServiceLib.Models.Dto;
namespace ServiceLib.Tests.Manager;
public class WebsiteAccessTests
{
    [Fact]
    public void ParseDomainsAndRejectBadInput()
    {
        Assert.Equal(new[] { "example.com", "sub.example.org" }, WebsiteAccessPolicy.Parse("https://EXAMPLE.com/a\nsub.example.org"));
        Assert.Null(WebsiteAccessPolicy.Parse("example.com invalid"));
        Assert.Null(WebsiteAccessPolicy.Parse("https://user@example.com"));
        Assert.Null(WebsiteAccessPolicy.Parse("1.2.3.4"));
        Assert.Null(WebsiteAccessPolicy.Parse(""));
    }
    [Theory]
    [InlineData(true, "proxy", "direct")]
    [InlineData(false, "direct", "proxy")]
    public void BuildsOrderedRules(bool include, string first, string rest)
    {
        var rules = WebsiteAccessPolicy.Build(new List<string> { "example.com" }, include);
        Assert.Equal(2, rules.Count);
        Assert.Equal(first, rules[0].OutboundTag);
        Assert.Equal("domain:example.com", Assert.Single(rules[0].Domain!));
        Assert.Equal(rest, rules[1].OutboundTag);
        Assert.Equal("tcp,udp", rules[1].Network);
    }
}
